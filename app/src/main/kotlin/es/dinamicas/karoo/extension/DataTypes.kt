package es.dinamicas.karoo.extension

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.RemoteViews
import es.dinamicas.karoo.ant.AntLinkStatus
import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.Angles
import es.dinamicas.karoo.data.AntController
import es.dinamicas.karoo.data.LiveState
import es.dinamicas.karoo.data.SegmentSummary
import es.dinamicas.karoo.data.Snapshot
import es.dinamicas.karoo.render.BottomMetricMode
import es.dinamicas.karoo.render.DynamicsPainter
import es.dinamicas.karoo.render.FieldKind
import es.dinamicas.karoo.v2.R
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.UUID

/** Modo actual del bloque inferior en el campo completo ("DINÁMICAS"): PCO o POSICIÓN. */
object FullBottomModeStore {
    const val ACTION_TOGGLE_BOTTOM_MODE = "es.dinamicas.karoo.v2.action.TOGGLE_BOTTOM_MODE"
    val mode = MutableStateFlow(BottomMetricMode.PCO)

    fun toggle() {
        mode.value = mode.value.next()
    }
}

/** Receptor disparado al pulsar sobre el campo gráfico completo para alternar PCO / posición. */
class ToggleBottomMetricReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == FullBottomModeStore.ACTION_TOGGLE_BOTTOM_MODE) {
            FullBottomModeStore.toggle()
        }
    }
}

/** Campo numérico: un único valor que el Karoo pinta con su estilo. */
class NumericDynamicsType(
    private val context: Context,
    extension: String,
    typeId: String,
    private val value: (LiveState) -> Double?,
) : DataTypeImpl(extension, typeId) {

    override fun startStream(emitter: Emitter<StreamState>) {
        val holder = "stream-$typeId-${UUID.randomUUID()}"
        AntController.acquire(context, holder)
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        scope.launch {
            AntController.live.collect { st ->
                val v = value(st)
                val out = when {
                    v != null && !v.isNaN() -> StreamState.Streaming(DataPoint(dataTypeId, mapOf(DataType.Field.SINGLE to v)))
                    st.status == AntLinkStatus.TRACKING -> StreamState.NotAvailable
                    else -> StreamState.Searching
                }
                emitter.onNext(out)
            }
        }
        emitter.setCancellable {
            scope.cancel()
            AntController.release(holder)
        }
    }
}

/** Campo gráfico: el gráfico se dibuja en un mapa de bits y se envía al Karoo una vez por segundo. */
class GraphicDynamicsType(
    extension: String,
    typeId: String,
    private val kind: FieldKind,
) : DataTypeImpl(extension, typeId) {

    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        // Cabecera propia dentro del gráfico.
        emitter.onNext(UpdateGraphicConfig(showHeader = false))
        val holder = "view-$typeId-${UUID.randomUUID()}"
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

        val togglePendingIntent: PendingIntent? = if (kind == FieldKind.FULL && !config.preview) {
            val intent = Intent(context, ToggleBottomMetricReceiver::class.java).apply {
                action = FullBottomModeStore.ACTION_TOGGLE_BOTTOM_MODE
            }
            PendingIntent.getBroadcast(
                context,
                typeId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            null
        }

        fun render(state: LiveState, bottomMode: BottomMetricMode) {
            val density = context.resources.displayMetrics.scaledDensity
            val textPx = config.textSize * density
            val (w, h) = config.viewSize
            val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            runCatching {
                val bmp = DynamicsPainter.renderField(kind, state, w, h, textPx, night, bottomMode)
                val rv = RemoteViews(context.packageName, R.layout.field_image)
                rv.setImageViewBitmap(R.id.field_image, bmp)
                if (togglePendingIntent != null) {
                    rv.setOnClickPendingIntent(R.id.field_image, togglePendingIntent)
                }
                emitter.updateView(rv)
            }.onFailure { Timber.w(it, "No se pudo dibujar el campo %s", typeId) }
        }

        if (config.preview) {
            scope.launch { render(PREVIEW, BottomMetricMode.PCO) }
        } else {
            AntController.acquire(context, holder)
            scope.launch {
                combine(AntController.live, FullBottomModeStore.mode) { st, mode -> st to mode }
                    .collect { (st, mode) -> render(st, mode) }
            }
        }
        emitter.setCancellable {
            scope.cancel()
            if (!config.preview) AntController.release(holder)
        }
    }

    companion object {
        /** Datos de ejemplo para la vista previa al editar las páginas del perfil. */
        val PREVIEW: LiveState by lazy {
            val s = Snapshot(
                timeMs = 0L, powerW = 235, cadenceRpm = 88, balanceRightPct = 51, position = RiderPosition.SEATED,
                pcoLeftMm = 3, pcoRightMm = -2,
                ppLeft = Angles(12.0, 205.0), pppLeft = Angles(65.0, 140.0),
                ppRight = Angles(18.0, 212.0), pppRight = Angles(70.0, 148.0),
            )
            LiveState(
                status = AntLinkStatus.TRACKING, now = s, avg3 = s, avg10 = s,
                ride = SegmentSummary(recordedS = 3600, pedalingS = 3400, seatedS = 3100, standingS = 300, standCount = 9),
            )
        }
    }
}

/** Todos los campos que ofrece la extensión (deben coincidir con res/xml/extension_info.xml). */
fun dinamicasTypes(context: Context, extension: String): List<DataTypeImpl> {
    fun num(id: String, f: (LiveState) -> Double?) = NumericDynamicsType(context, extension, id, f)
    return listOf(
        GraphicDynamicsType(extension, "dinamicas", FieldKind.FULL),
        GraphicDynamicsType(extension, "fase-potencia", FieldKind.PHASE),
        GraphicDynamicsType(extension, "pco", FieldKind.PCO),
        GraphicDynamicsType(extension, "posicion", FieldKind.POSITION),
        num("fp-izq") { it.avg3?.ppLeft?.arc },
        num("fp-der") { it.avg3?.ppRight?.arc },
        num("fpp-izq") { it.avg3?.pppLeft?.arc },
        num("fpp-der") { it.avg3?.pppRight?.arc },
        num("pco-izq") { it.avg3?.pcoLeftMm?.toDouble() },
        num("pco-der") { it.avg3?.pcoRightMm?.toDouble() },
        num("pct-de-pie") { it.ride?.standingPct },
        num("veces-de-pie") { it.ride?.standCount?.toDouble() },
    )
}