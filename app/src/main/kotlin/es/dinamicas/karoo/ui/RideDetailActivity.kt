package es.dinamicas.karoo.ui

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.LogRow
import es.dinamicas.karoo.data.RideStore
import es.dinamicas.karoo.data.RideSummary
import es.dinamicas.karoo.data.SegmentSummary
import es.dinamicas.karoo.data.Snapshot
import es.dinamicas.karoo.render.DynamicsPainter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Análisis de una actividad: resumen, gráficos medios, series temporales y vueltas. */
class RideDetailActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = vertical()
        setContentView(ScrollView(this).apply { addView(root) })
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        val store = RideStore(this)
        val summary = store.load(id)
        if (summary == null) {
            root.addFull(titleText("Actividad no encontrada"))
            return
        }
        showSummary(summary)
        root.addFull(sectionText("Evolución"))
        val loading = bodyText("Cargando el registro…", quiet = true)
        root.addFull(loading)
        scope.launch {
            val rows = withContext(Dispatchers.IO) { store.readRows(id) }
            root.removeView(loading)
            showSeries(rows)
            showLaps(summary)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun f0(v: Double?, unit: String = ""): String = v?.let { String.format(Locale.US, "%.0f%s", it, unit) } ?: "—"
    private fun pco(v: Double?): String = v?.let { String.format(Locale.US, "%+.1f mm", it) } ?: "—"

    private fun showSummary(r: RideSummary) {
        val fmt = SimpleDateFormat("EEEE d 'de' MMMM yyyy, HH:mm", Locale.forLanguageTag("es-ES"))
        val a = r.activity
        root.addFull(titleText(fmt.format(Date(r.startMs)).replaceFirstChar { it.uppercase() }))
        root.addFull(
            bodyText(
                "Grabado ${DynamicsPainter.duration(a.recordedS)} · pedaleando ${DynamicsPainter.duration(a.pedalingS)}" +
                    " · potencia media ${f0(a.avgPower, " W")}",
                quiet = true,
            ),
        )
        if (!a.hasDynamics) {
            root.addFull(
                bodyText(
                    "No llegaron datos de dinámicas. Comprueba que los pedales estén vinculados al Karoo por Bluetooth " +
                        "(no por ANT+) y que el medidor elegido en «Pedales y ajustes» sea el tuyo.",
                ),
            )
        }

        // Fase de potencia
        root.addFull(sectionText("Fase de potencia (media)"))
        root.addFull(CranksView(this).apply { data = Snapshot(0L, ppLeft = a.ppLeft, pppLeft = a.pppLeft, ppRight = a.ppRight, pppRight = a.pppRight) }, dpi(260))
        root.addFull(
            bodyText(
                "Izquierda: ${DynamicsPainter.anglesText(a.ppLeft)} (${DynamicsPainter.deg(a.ppLeft?.arc)}) · " +
                    "pico ${DynamicsPainter.anglesText(a.pppLeft)} (${DynamicsPainter.deg(a.pppLeft?.arc)})\n" +
                    "Derecha: ${DynamicsPainter.anglesText(a.ppRight)} (${DynamicsPainter.deg(a.ppRight?.arc)}) · " +
                    "pico ${DynamicsPainter.anglesText(a.pppRight)} (${DynamicsPainter.deg(a.pppRight?.arc)})",
            ),
        )

        // PCO
        root.addFull(sectionText("Desplazamiento del centro de la plataforma"))
        root.addFull(
            PedalsView(this).apply {
                left = a.pcoLeft; right = a.pcoRight
                histLeft = a.pcoHistLeft; histRight = a.pcoHistRight
            },
            dpi(150),
        )
        root.addFull(
            bodyText(
                "Izquierdo ${pco(a.pcoLeft)} (dispersión ${a.pcoLeftSd?.let { String.format(Locale.US, "%.1f mm", it) } ?: "—"}) · " +
                    "derecho ${pco(a.pcoRight)} (dispersión ${a.pcoRightSd?.let { String.format(Locale.US, "%.1f mm", it) } ?: "—"})",
            ),
        )

        // Posición
        root.addFull(sectionText("Sentado / de pie"))
        root.addFull(SplitBarView(this).apply { seatedS = a.seatedS; standingS = a.standingS }, dpi(18))
        root.addFull(
            bodyText(
                "Sentado ${DynamicsPainter.duration(a.seatedS)} · ${f0(a.avgPowerSeated, " W")} de media · " +
                    "máx. ${a.maxPowerSeated?.let { "$it W" } ?: "—"} · ${f0(a.avgCadenceSeated, " rpm")}\n" +
                    "De pie ${DynamicsPainter.duration(a.standingS)} · ${f0(a.avgPowerStanding, " W")} de media · " +
                    "máx. ${a.maxPowerStanding?.let { "$it W" } ?: "—"} · ${f0(a.avgCadenceStanding, " rpm")}\n" +
                    "Veces de pie: ${a.standCount}" + (a.standingPct?.let { String.format(Locale.US, " · %.0f %% del tiempo", it) } ?: ""),
            ),
        )

        // Eficacia del par y suavidad
        if (a.teLeft != null || a.psLeft != null) {
            root.addFull(sectionText("Eficacia del par y suavidad"))
            root.addFull(
                bodyText(
                    "Eficacia del par: ${f0(a.teLeft, " %")} / ${f0(a.teRight, " %")}\n" +
                        "Suavidad de pedaleo: ${f0(a.psLeft, " %")} / ${f0(a.psRight, " %")}",
                ),
            )
        }
    }

    private fun showSeries(rows: List<LogRow>) {
        if (rows.isEmpty()) {
            root.addFull(bodyText("Sin registro segundo a segundo.", quiet = true))
            return
        }
        val t = uiTheme()
        val buckets = 300
        val duration = rows.last().elapsedS
        fun seriesOf(sel: (Snapshot) -> Float?): FloatArray =
            TimeSeriesView.downsample(rows.map { r -> if (r.snap.pedaling) sel(r.snap) ?: Float.NaN else Float.NaN }, buckets)

        val positions: Array<RiderPosition?> = run {
            val n = minOf(buckets, rows.size)
            Array(n) { b ->
                val from = rows.size * b / n
                val to = maxOf(from + 1, rows.size * (b + 1) / n)
                val slice = rows.subList(from, to).mapNotNull { it.snap.position?.takeIf { _ -> it.snap.pedaling } }
                if (slice.isEmpty()) null
                else if (slice.count { it.isStanding } * 2 > slice.size) RiderPosition.STANDING else RiderPosition.SEATED
            }
        }

        root.addFull(
            TimeSeriesView(this).apply {
                title = "Potencia"; unit = ""
                series = listOf(TimeSeriesView.Series("W", seriesOf { it.powerW?.toFloat() }, t.text))
                this.positions = positions
                durationS = duration
            },
            dpi(170),
        )
        root.addFull(
            TimeSeriesView(this).apply {
                title = "Amplitud FP"; unit = "°"
                series = listOf(
                    TimeSeriesView.Series("izq.", seriesOf { it.ppLeft?.arc?.toFloat() }, t.phase),
                    TimeSeriesView.Series("der.", seriesOf { it.ppRight?.arc?.toFloat() }, t.peak),
                )
                durationS = duration
            },
            dpi(170),
        )
        root.addFull(
            TimeSeriesView(this).apply {
                title = "Amplitud FP pico"; unit = "°"
                series = listOf(
                    TimeSeriesView.Series("izq.", seriesOf { it.pppLeft?.arc?.toFloat() }, t.phase),
                    TimeSeriesView.Series("der.", seriesOf { it.pppRight?.arc?.toFloat() }, t.peak),
                )
                durationS = duration
            },
            dpi(170),
        )
        root.addFull(
            TimeSeriesView(this).apply {
                title = "PCO"; unit = ""
                series = listOf(
                    TimeSeriesView.Series("izq. mm", seriesOf { it.pcoLeftMm?.toFloat() }, t.phase),
                    TimeSeriesView.Series("der. mm", seriesOf { it.pcoRightMm?.toFloat() }, t.peak),
                )
                durationS = duration
            },
            dpi(170),
        )
        root.addFull(bodyText("Franja bajo la potencia: azul sentado, naranja de pie.", quiet = true))
    }

    private fun lapLine(i: Int, s: SegmentSummary): String {
        val pp = "FP ${DynamicsPainter.deg(s.ppLeft?.arc)}/${DynamicsPainter.deg(s.ppRight?.arc)}"
        val pco = "PCO ${s.pcoLeft?.let { String.format(Locale.US, "%+.0f", it) } ?: "—"}/${s.pcoRight?.let { String.format(Locale.US, "%+.0f", it) } ?: "—"}"
        val stand = s.standingPct?.let { String.format(Locale.US, "de pie %.0f %%", it) } ?: "de pie —"
        return "Vuelta ${i + 1} · ${DynamicsPainter.duration(s.recordedS)} · ${f0(s.avgPower, " W")} · $pp · $pco · $stand"
    }

    private fun showLaps(r: RideSummary) {
        if (r.laps.size < 2) return
        root.addFull(sectionText("Vueltas"))
        r.laps.forEachIndexed { i, s -> root.addFull(bodyText(lapLine(i, s))) }
    }

    companion object {
        const val EXTRA_ID = "ride_id"
    }
}
