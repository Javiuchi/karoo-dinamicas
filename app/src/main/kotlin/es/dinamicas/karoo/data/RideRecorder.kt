package es.dinamicas.karoo.data

import timber.log.Timber
import java.io.BufferedWriter
import java.io.FileWriter

/**
 * Grabación de una actividad: acumula estadísticas de la actividad y de cada vuelta y escribe el registro
 * segundo a segundo. No es thread-safe: la extensión lo usa desde un único hilo.
 */
class RideRecorder private constructor(
    private val store: RideStore,
    val id: Long,
    private val startMs: Long,
    private val deviceNumber: Int,
) {
    private val activity = SegmentStats()
    private val finishedLaps = mutableListOf<SegmentSummary>()
    private var lap = SegmentStats()
    private var lapIndex = 0
    private var lapSeconds = 0
    private var elapsedS = 0
    private var writer: BufferedWriter? = null
    private var rowsSinceFlush = 0

    @Volatile var lastActivitySummary: SegmentSummary = SegmentSummary()
        private set
    @Volatile var lastLapSummary: SegmentSummary = SegmentSummary()
        private set

    private fun openWriter(append: Boolean) {
        val f = store.csvFile(id)
        val isNew = !f.exists() || !append
        writer = BufferedWriter(FileWriter(f, append)).also {
            if (isNew) {
                it.write(RideStore.HEADER)
                it.newLine()
            }
        }
    }

    /** Un segundo grabado. */
    fun onSecond(s: Snapshot) {
        elapsedS++
        lapSeconds++
        activity.add(s)
        lap.add(s)
        runCatching {
            writer?.write(RideStore.formatRow(LogRow(elapsedS, lapIndex, s)))
            writer?.newLine()
            if (++rowsSinceFlush >= FLUSH_EVERY) {
                writer?.flush()
                rowsSinceFlush = 0
            }
        }.onFailure { Timber.w(it, "No se pudo escribir el registro") }
        lastActivitySummary = activity.summary()
        lastLapSummary = lap.summary()
    }

    /** Nueva vuelta. Se ignora si la vuelta actual está vacía (el Karoo avisa también al empezar). */
    fun newLap(force: Boolean = false) {
        if (!force && lapSeconds == 0) return
        finishedLaps.add(lap.summary())
        lap = SegmentStats()
        lapSeconds = 0
        lapIndex++
        lastLapSummary = lap.summary()
    }

    val currentLapIndex: Int get() = lapIndex

    /** Guarda el resumen (en pausa y al terminar). */
    fun persist(finished: Boolean) {
        runCatching { writer?.flush() }
        rowsSinceFlush = 0
        val laps = finishedLaps + lap.summary()
        store.save(
            RideSummary(
                id = id,
                startMs = startMs,
                endMs = System.currentTimeMillis(),
                deviceNumber = deviceNumber,
                finished = finished,
                activity = activity.summary(),
                laps = laps,
            ),
        )
    }

    fun finish() {
        persist(finished = true)
        runCatching { writer?.close() }
        writer = null
    }

    companion object {
        private const val FLUSH_EVERY = 30
        private const val MAX_RESUME_GAP_MS = 30 * 60 * 1000L

        fun start(store: RideStore, deviceNumber: Int, now: Long = System.currentTimeMillis()): RideRecorder =
            RideRecorder(store, now, now, deviceNumber).also {
                it.openWriter(append = false)
                it.persist(finished = false)
            }

        /**
         * Continúa una actividad sin terminar (la extensión se reinició a mitad de ruta): rehace las
         * estadísticas leyendo el registro y sigue escribiendo a continuación.
         */
        fun resume(store: RideStore, id: Long, now: Long = System.currentTimeMillis()): RideRecorder? {
            val summary = store.load(id) ?: return null
            if (summary.finished) return null
            if (now - summary.endMs > MAX_RESUME_GAP_MS) {
                // Actividad antigua que no se cerró (la extensión se paró antes del final): se da por terminada.
                store.save(summary.copy(finished = true))
                return null
            }
            val rec = RideRecorder(store, id, summary.startMs, summary.deviceNumber)
            for (row in store.readRows(id)) {
                while (rec.lapIndex < row.lap) rec.newLap(force = true)
                rec.elapsedS = row.elapsedS
                rec.lapSeconds++
                rec.activity.add(row.snap)
                rec.lap.add(row.snap)
            }
            rec.lastActivitySummary = rec.activity.summary()
            rec.lastLapSummary = rec.lap.summary()
            rec.openWriter(append = true)
            return rec
        }
    }
}
