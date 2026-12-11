package es.dinamicas.karoo.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import es.dinamicas.karoo.ant.AntLinkStatus
import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.Angles
import es.dinamicas.karoo.data.LiveState
import es.dinamicas.karoo.data.PhaseDisplayConfig
import es.dinamicas.karoo.data.SegmentSummary
import es.dinamicas.karoo.data.Snapshot
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Colores para día y noche con contraste limpio y lectura rápida en carretera. */
class Theme(val night: Boolean) {
    val background = if (night) Color.BLACK else Color.WHITE
    val surface = if (night) Color.rgb(20, 24, 30) else Color.rgb(242, 245, 248)
    val text = if (night) Color.rgb(246, 248, 250) else Color.rgb(15, 18, 22)
    val quiet = if (night) Color.rgb(168, 176, 188) else Color.rgb(78, 88, 100)
    val grid = if (night) Color.rgb(78, 86, 98) else Color.rgb(186, 194, 204)
    val phase = if (night) Color.rgb(56, 212, 235) else Color.rgb(8, 136, 168)
    val peak = if (night) Color.rgb(255, 168, 52) else Color.rgb(224, 108, 12)
    val avgPhase = if (night) Color.rgb(172, 240, 252) else Color.rgb(14, 116, 144)
    val avgPeak = if (night) Color.rgb(255, 214, 153) else Color.rgb(180, 83, 9)
    val pcoNeg = if (night) Color.rgb(74, 222, 128) else Color.rgb(21, 128, 61)
    val pcoPos = if (night) Color.rgb(251, 146, 60) else Color.rgb(194, 65, 12)
    val standing = peak
    val seated = phase
    val warning = if (night) Color.rgb(255, 112, 112) else Color.rgb(185, 28, 28)
}

enum class FieldKind { FULL, PHASE, PCO, POSITION }

/** Dibujo de los gráficos de Dinámicas, compartido por los campos en vivo y la pantalla de análisis. */
object DynamicsPainter {

    /** Límite de píxeles del mapa de bits que viaja al Karoo en cada actualización (RGB_565 = 2 bytes/px). */
    private const val MAX_PIXELS = 160_000

    private val sansRegular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val sansBold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    private val condensedBold: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val dashEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)

    private fun makeTextPaint(
        color: Int,
        sizePx: Float,
        bold: Boolean = false,
        condensed: Boolean = false,
        align: Paint.Align = Paint.Align.CENTER,
    ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = sizePx
        textAlign = align
        typeface = when {
            condensed -> condensedBold
            bold -> sansBold
            else -> sansRegular
        }
    }

    private fun makeStrokePaint(
        color: Int,
        width: Float,
        dashed: Boolean = false,
    ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = width
        if (dashed) pathEffect = dashEffect
    }

    private fun makeFillPaint(color: Int, alpha: Int = 255): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
        this.alpha = alpha
    }

    fun deg(v: Double?): String = v?.let { "${it.roundToInt()}°" } ?: "—"

    fun anglesText(a: Angles?): String = a?.let { "${it.start.roundToInt()}°–${it.end.roundToInt()}°" } ?: "—"

    private fun rangeParensText(a: Angles?): String = a?.let { "(${it.start.roundToInt()}°–${it.end.roundToInt()}°)" } ?: "(—)"

    fun mmText(v: Double?): String =
        v?.let { String.format(Locale.US, "%+d mm", it.roundToInt()).replace('-', '−') } ?: "— mm"

    fun duration(s: Int): String {
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.US, "%d:%02d", m, sec)
    }

    fun statusMessage(status: AntLinkStatus): String? = when (status) {
        AntLinkStatus.TRACKING -> null
        AntLinkStatus.SEARCHING -> "Buscando pedales por ANT+…"
        AntLinkStatus.STARTING -> "Conectando con ANT+…"
        AntLinkStatus.NO_CHANNEL -> "ANT+ ocupado. Vincula los pedales al Karoo por Bluetooth"
        AntLinkStatus.NO_ANT_SERVICE -> "Este dispositivo no tiene ANT+"
        AntLinkStatus.STOPPED -> "Dinámicas en pausa"
    }

    private fun fitTextSize(
        desiredPx: Float,
        minPx: Float,
        text: String,
        maxWidth: Float,
        bold: Boolean = true,
        condensed: Boolean = false,
    ): Float {
        var sz = max(minPx, desiredPx)
        val p = makeTextPaint(Color.WHITE, sz, bold = bold, condensed = condensed)
        while (p.measureText(text) > maxWidth && sz > minPx) {
            sz *= 0.93f
            p.textSize = sz
        }
        return max(minPx, sz)
    }

    // ---------------------------------------------------------------- piezas

    /**
     * Círculo de biela: 0° arriba, en el sentido del pedaleo (horario). Arco exterior = fase de potencia,
     * arco interior = fase de potencia máxima.
     */
    fun drawCrank(
        c: Canvas, cx: Float, cy: Float, r: Float,
        pp: Angles?, ppp: Angles?, label: String, theme: Theme, textPx: Float,
        showAngles: Boolean = true, maxTextWidth: Float = r * 2.8f,
    ) {
        val safeR = max(10f, r)
        val trackW = max(2f, safeR * 0.11f)
        c.drawCircle(cx, cy, safeR, makeStrokePaint(theme.grid, trackW))

        val ri = safeR * 0.65f
        val innerTrackW = max(1.8f, safeR * 0.09f)
        c.drawCircle(cx, cy, ri, makeStrokePaint(theme.grid, innerTrackW))

        for (a in 0 until 360 step 90) {
            val rad = Math.toRadians(a.toDouble() - 90.0)
            val isTop = a == 0
            val w = max(1.8f, safeR * (if (isTop) 0.06f else 0.035f))
            val color = if (isTop) theme.text else theme.quiet
            val rIn = if (isTop) ri * 0.74f else ri + (safeR - ri) * 0.22f
            val rOut = safeR - trackW * 0.5f
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            c.drawLine(
                cx + rIn * cosA,
                cy + rIn * sinA,
                cx + rOut * cosA,
                cy + rOut * sinA,
                makeStrokePaint(color, w),
            )
        }

        pp?.let {
            val bandOuter = safeR - trackW * 0.5f
            val bandInner = ri + innerTrackW * 0.5f
            val maxBand = max(2.5f, bandOuter - bandInner)
            val w = max(3.2f, min(safeR * 0.17f, maxBand * 0.78f))
            val arcR = max(2.5f, bandOuter - w * 0.5f)
            val oval = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            c.drawArc(
                oval,
                (it.start - 90.0).toFloat(),
                max(2.0, it.arc).toFloat(),
                false,
                makeStrokePaint(theme.phase, w),
            )
        }

        ppp?.let {
            val innerMax = ri - innerTrackW * 0.5f
            val w = max(3.2f, min(safeR * 0.17f, innerMax * 0.36f))
            val arcRi = max(2.5f, innerMax - w * 0.5f)
            val oval = RectF(cx - arcRi, cy - arcRi, cx + arcRi, cy + arcRi)
            c.drawArc(
                oval,
                (it.start - 90.0).toFloat(),
                max(2.0, it.arc).toFloat(),
                false,
                makeStrokePaint(theme.peak, w),
            )
        }

        val stableLabelSize = max(13f, min(ri * 0.68f, textPx * 0.90f))
        val lp = makeTextPaint(theme.text, stableLabelSize, bold = true, condensed = false)
        c.drawText(label, cx, cy + lp.textSize * 0.35f, lp)

        if (showAngles) {
            val angles = anglesText(pp)
            val peak = "pico " + anglesText(ppp)

            val apSize = fitTextSize(min(textPx * 0.82f, safeR * 0.48f), 12f, angles, maxTextWidth, bold = true, condensed = false)
            val pkSize = fitTextSize(min(textPx * 0.68f, safeR * 0.40f), 11f, peak, maxTextWidth, bold = true, condensed = false)

            val y1 = cy + safeR + trackW * 0.5f + apSize * 1.12f
            c.drawText(angles, cx, y1, makeTextPaint(theme.text, apSize, bold = true, condensed = false))
            c.drawText(peak, cx, y1 + pkSize * 1.18f, makeTextPaint(theme.peak, pkSize, bold = true, condensed = false))
        }
    }

    private data class DualColLine(
        val left: String,
        val right: String,
        val color: Int,
        val isSubRange: Boolean,
    )

    /**
     * Campo de fase de potencia configurable:
     * - Si el espacio es reducido (como en cajas de 4 filas con datos) o se ocultan los gráficos,
     *   muestra los datos instantáneos arriba, una línea divisoria y los datos medios abajo sin
     *   aplastar los círculos.
     * - En pantalla completa (6 filas) aprovecha la altura para dibujar círculos I y D grandes y claros.
     */
    fun drawPhaseField(
        c: Canvas,
        area: RectF,
        state: LiveState,
        theme: Theme,
        textPx: Float,
        config: PhaseDisplayConfig = PhaseDisplayConfig(),
    ) {
        val nowSnap = state.now
        val ride = state.ride

        val topLines = buildList {
            if (config.showNowPp) {
                add(DualColLine("FP ${deg(nowSnap.ppLeft?.arc)}", "FP ${deg(nowSnap.ppRight?.arc)}", theme.phase, isSubRange = false))
                if (config.showNowPpRange) {
                    add(DualColLine(rangeParensText(nowSnap.ppLeft), rangeParensText(nowSnap.ppRight), theme.phase, isSubRange = true))
                }
            }
            if (config.showNowPpp) {
                add(DualColLine("P ${deg(nowSnap.pppLeft?.arc)}", "P ${deg(nowSnap.pppRight?.arc)}", theme.peak, isSubRange = false))
                if (config.showNowPppRange) {
                    add(DualColLine(rangeParensText(nowSnap.pppLeft), rangeParensText(nowSnap.pppRight), theme.peak, isSubRange = true))
                }
            }
        }

        val botLines = buildList {
            if (config.showAvgPp) {
                add(DualColLine("Med FP ${deg(ride?.ppLeft?.arc)}", "Med FP ${deg(ride?.ppRight?.arc)}", theme.avgPhase, isSubRange = false))
                if (config.showAvgPpRange) {
                    add(DualColLine(rangeParensText(ride?.ppLeft), rangeParensText(ride?.ppRight), theme.avgPhase, isSubRange = true))
                }
            }
            if (config.showAvgPpp) {
                add(DualColLine("Med P ${deg(ride?.pppLeft?.arc)}", "Med P ${deg(ride?.pppRight?.arc)}", theme.avgPeak, isSubRange = false))
                if (config.showAvgPppRange) {
                    add(DualColLine(rangeParensText(ride?.pppLeft), rangeParensText(ride?.pppRight), theme.avgPeak, isSubRange = true))
                }
            }
        }

        val halfW = area.width() / 2f
        val colTextMaxW = max(24f, halfW * 0.90f)
        val cxL = area.left + halfW * 0.5f
        val cxR = area.left + halfW * 1.5f

        val nowMainSize = fitTextSize(
            desiredPx = textPx * 0.88f,
            minPx = 15f,
            text = "FP 188°",
            maxWidth = colTextMaxW,
            bold = true,
            condensed = false,
        )
        val nowSubSize = fitTextSize(
            desiredPx = nowMainSize * 0.84f,
            minPx = 13f,
            text = "(359°–199°)",
            maxWidth = colTextMaxW,
            bold = true,
            condensed = false,
        )

        val avgMainSize = fitTextSize(
            desiredPx = nowMainSize * 0.80f,
            minPx = 14f,
            text = "Med FP 188°",
            maxWidth = colTextMaxW,
            bold = true,
            condensed = false,
        )
        val avgSubSize = fitTextSize(
            desiredPx = avgMainSize * 0.86f,
            minPx = 12f,
            text = "(359°–199°)",
            maxWidth = colTextMaxW,
            bold = true,
            condensed = false,
        )

        fun heightOfLines(lines: List<DualColLine>, mainSz: Float, subSz: Float): Float {
            if (lines.isEmpty()) return 0f
            var total = 0f
            for (i in lines.indices) {
                val line = lines[i]
                val sz = if (line.isSubRange) subSz else mainSz
                if (i == 0) {
                    total += sz * 0.92f
                } else {
                    val gapFactor = if (line.isSubRange) 1.04f else 1.24f
                    total += sz * gapFactor
                }
            }
            return total
        }

        fun drawLineList(lines: List<DualColLine>, startY: Float, mainSz: Float, subSz: Float)