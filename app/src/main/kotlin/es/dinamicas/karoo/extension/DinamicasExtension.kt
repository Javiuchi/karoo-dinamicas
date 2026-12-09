package es.dinamicas.karoo.extension

import es.dinamicas.karoo.BuildConfig
import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.AntController
import es.dinamicas.karoo.data.DynamicsHub
import es.dinamicas.karoo.data.Prefs
import es.dinamicas.karoo.data.RideRecorder
import es.dinamicas.karoo.data.RideStore
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.models.FitEffect
import io.hammerhead.karooext.models.Lap
import io.hammerhead.karooext.models.RideState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.Executors

/**
 * Servicio de la extensión. El Karoo lo arranca cuando hace falta (campos en pantalla, grabación del FIT).
 *
 * - Abre el canal ANT+ mientras hay una actividad en curso o un campo visible (AntController).
 * - Graba cada segundo de la actividad: registro local + valores en el FIT del Karoo.
 */
class DinamicasExtension : KarooExtension(EXTENSION_ID, BuildConfig.VERSION_NAME) {

    private lateinit var karooSystem: KarooSystemService
    private lateinit var prefs: Prefs
    private lateinit var store: RideStore

    /** Un solo hilo para la grabación: el registro y el FIT nunca se pisan. */
    private val rideDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val rideScope = CoroutineScope(rideDispatcher + SupervisorJob())

    private var recorder: RideRecorder? = null
    private var recording = false
    private var ticker: Job? = null
    private var holdsAnt = false
    @Volatile private var fitEmitter: Emitter<FitEffect>? = null
    private var lastPosition: RiderPosition? = null
    private var secondsSinceSession = 0
    private val consumers = mutableListOf<String>()

    override val types: List<DataTypeImpl> by lazy { dinamicasTypes(applicationContext, EXTENSION_ID) }

    override fun onCreate() {
        super.onCreate()
        if (Timber.treeCount == 0) Timber.plant(Timber.DebugTree())
        prefs = Prefs(this)
        store = RideStore(this)
        karooSystem = KarooSystemService(applicationContext)
        AntController.rideSummaryProvider = {
            val r = recorder
            if (r == null) null to null else r.lastActivitySummary to r.lastLapSummary
        }
        karooSystem.connect { connected -> Timber.i("Karoo conectado: %b", connected) }
        consumers += karooSystem.addConsumer { state: RideState -> rideScope.launch { onRideState(state) } }
        consumers += karooSystem.addConsumer { lap: Lap -> rideScope.launch { onLap(lap) } }
    }

    override fun onDestroy() {
        consumers.forEach { runCatching { karooSystem.removeConsumer(it) } }
        consumers.clear()
        rideScope.launch {
            ticker?.cancel()
            recorder?.persist(finished = false)
        }
        runCatching { karooSystem.disconnect() }
        if (holdsAnt) AntController.release(HOLDER_RIDE)
        AntController.rideSummaryProvider = null
        rideScope.launch { }.invokeOnCompletion {
            rideScope.cancel()
            rideDispatcher.close()
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------------ actividad

    private fun ensureRecorder(): RideRecorder {
        recorder?.let { return it }
        val pending = prefs.currentRideId
        val rec = (if (pending != 0L) RideRecorder.resume(store, pending) else null)
            ?: RideRecorder.start(store, prefs.deviceNumber)
        prefs.currentRideId = rec.id
        recorder = rec
        lastPosition = null
        secondsSinceSession = 0
        Timber.i("Actividad %d", rec.id)
        return rec
    }

    private fun holdAnt() {
        if (!holdsAnt) {
            holdsAnt = true
            AntController.acquire(applicationContext, HOLDER_RIDE)
        }
    }

    private fun dropAnt() {
        if (holdsAnt) {
            holdsAnt = false
            AntController.release(HOLDER_RIDE)
        }
    }

    private fun onRideState(state: RideState) {
        when (state) {
            is RideState.Recording -> {
                ensureRecorder()
                holdAnt()
                recording = true
                startTicker()
            }
            is RideState.Paused -> {
                recording = false
                ticker?.cancel()
                ticker = null
                ensureRecorder()
                holdAnt()
                writeSession()
                recorder?.persist(finished = false)
            }
            is RideState.Idle -> {
                recording = false
                ticker?.cancel()
                ticker = null
                val rec = recorder ?: prefs.currentRideId.takeIf { it != 0L }?.let { RideRecorder.resume(store, it) }
                rec?.let {
                    it.finish()
                    Timber.i("Actividad %d terminada", it.id)
                }
                recorder = null
                prefs.currentRideId = 0L
                dropAnt()
            }
        }
    }

    private fun onLap(lap: Lap) {
        if (recorder == null) return
        Timber.d("Vuelta %d", lap.number)
        recorder?.newLap()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = rideScope.launch {
            while (isActive) {
                delay(1_000L - (System.currentTimeMillis() % 1_000L))
                if (recording) onSecond()
            }
        }
    }

    private fun onSecond() {
        val rec = recorder ?: return
        val snap = DynamicsHub.snapshot()
        rec.onSecond(snap)
        val emitter = fitEmitter
        if (emitter == null) {
            if (++secondsSinceSession >= SESSION_EVERY_S) {
                secondsSinceSession = 0
                rec.persist(finished = false)
            }
            return
        }
        val writeTePs = prefs.writeNativeTePs
        FitFields.record(snap, writeTePs)?.let { emitter.onNext(it) }
        // Evento nativo al cambiar de sentado a de pie y al revés (las transiciones cuentan con la posición final).
        snap.position?.let { pos ->
            val prevStanding = lastPosition?.isStanding
            if (prevStanding != null && prevStanding != pos.isStanding) {
                emitter.onNext(FitFields.positionEvent(if (pos.isStanding) RiderPosition.STANDING else RiderPosition.SEATED))
            }
            lastPosition = pos
        }
        if (++secondsSinceSession >= SESSION_EVERY_S) {
            writeSession()
            rec.persist(finished = false)
        }
    }

    private fun writeSession() {
        secondsSinceSession = 0
        val rec = recorder ?: return
        val emitter = fitEmitter ?: return
        FitFields.session(rec.lastActivitySummary, prefs.writeNativeTePs)?.let { emitter.onNext(it) }
    }

    // ------------------------------------------------------------------ FIT

    override fun startFit(emitter: Emitter<FitEffect>) {
        Timber.d("startFit")
        fitEmitter = emitter
        emitter.setCancellable {
            Timber.d("stopFit")
            if (fitEmitter === emitter) fitEmitter = null
        }
    }

    companion object {
        const val EXTENSION_ID = "dinamicas"
        private const val HOLDER_RIDE = "ride"

        /** El resumen se reescribe cada minuto ("el último gana"), además de en cada pausa. */
        private const val SESSION_EVERY_S = 60
    }
}
