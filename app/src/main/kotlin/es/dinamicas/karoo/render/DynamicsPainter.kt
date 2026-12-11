// v2.11 - bicicleta enmarcada en el hueco de dos líneas entre POSICIÓN y SENTADO
package es.dinamicas.karoo.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import es.dinamicas.karoo.ant.AntLinkStatus
import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.Angles
import es.dinamicas.karoo.data.LiveState
import es.dinamicas.karoo.data.PhaseDisplayConfig
import es.dinamicas.karoo.data.SegmentSummary
import es.dinamicas.karoo.data.Snapshot
import es.dinamicas.karoo.data.WarningThresholds
import java.util.Locale
import kotlin.math.abs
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
        strokeJoin = Paint.Join.ROUND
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

    private fun isPcoOutOfRange(pcoMm: Double?, maxMm: Int): Boolean {
        if (pcoMm == null || maxMm <= 0) return false
        return abs(pcoMm) > maxMm.toDouble()
    }

    private fun isArcOutOfStandardRange(
        angles: Angles?,
        minDeg: Double,
        maxDeg: Double,
        tolerancePct: Int,
    ): Boolean {
        if (angles == null || tolerancePct <= 0) return false
        val factor = tolerancePct / 100.0
        val low = minDeg * (1.0 - factor)
        val high = maxDeg * (1.0 + factor)
        val arcDeg = angles.arc
        return arcDeg < low || arcDeg > high
    }

    fun duration(s: Int): String {
        val safe = max(0, s)
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val sec = safe % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.US, "%d:%02d", m, sec)
    }

    private fun readableDuration(s: Int): String {
        val safe = max(0, s)
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val sec = safe % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %02dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %02ds", m, sec)
            else -> String.format(Locale.US, "%ds", sec)
        }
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
        ppWarning: Boolean = false, pppWarning: Boolean = false,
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
            val ppColor = if (ppWarning) theme.warning else theme.phase
            c.drawArc(
                oval,
                (it.start - 90.0).toFloat(),
                max(2.0, it.arc).toFloat(),
                false,
                makeStrokePaint(ppColor, w),
            )
        }

        ppp?.let {
            val innerMax = ri - innerTrackW * 0.5f
            val w = max(3.2f, min(safeR * 0.17f, innerMax * 0.36f))
            val arcRi = max(2.5f, innerMax - w * 0.5f)
            val oval = RectF(cx - arcRi, cy - arcRi, cx + arcRi, cy + arcRi)
            val pppColor = if (pppWarning) theme.warning else theme.peak
            c.drawArc(
                oval,
                (it.start - 90.0).toFloat(),
                max(2.0, it.arc).toFloat(),
                false,
                makeStrokePaint(pppColor, w),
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
            c.drawText(angles, cx, y1, makeTextPaint(if (ppWarning) theme.warning else theme.text, apSize, bold = true, condensed = false))
            c.drawText(peak, cx, y1 + pkSize * 1.18f, makeTextPaint(if (pppWarning) theme.warning else theme.peak, pkSize, bold = true, condensed = false))
        }
    }

    private data class DualColLine(
        val left: String,
        val right: String,
        val leftColor: Int,
        val rightColor: Int,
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
        thresholds: WarningThresholds = WarningThresholds(),
    ) {
        val nowSnap = state.now
        val ride = state.ride

        val ppLeftWarn = isArcOutOfStandardRange(
            nowSnap.ppLeft,
            WarningThresholds.STANDARD_PP_MIN_DEG,
            WarningThresholds.STANDARD_PP_MAX_DEG,
            thresholds.ppLeftTolerancePct,
        )
        val ppRightWarn = isArcOutOfStandardRange(
            nowSnap.ppRight,
            WarningThresholds.STANDARD_PP_MIN_DEG,
            WarningThresholds.STANDARD_PP_MAX_DEG,
            thresholds.ppRightTolerancePct,
        )
        val pppLeftWarn = isArcOutOfStandardRange(
            nowSnap.pppLeft,
            WarningThresholds.STANDARD_PPP_MIN_DEG,
            WarningThresholds.STANDARD_PPP_MAX_DEG,
            thresholds.pppLeftTolerancePct,
        )
        val pppRightWarn = isArcOutOfStandardRange(
            nowSnap.pppRight,
            WarningThresholds.STANDARD_PPP_MIN_DEG,
            WarningThresholds.STANDARD_PPP_MAX_DEG,
            thresholds.pppRightTolerancePct,
        )

        val avgPpLeftWarn = isArcOutOfStandardRange(
            ride?.ppLeft,
            WarningThresholds.STANDARD_PP_MIN_DEG,
            WarningThresholds.STANDARD_PP_MAX_DEG,
            thresholds.ppLeftTolerancePct,
        )
        val avgPpRightWarn = isArcOutOfStandardRange(
            ride?.ppRight,
            WarningThresholds.STANDARD_PP_MIN_DEG,
            WarningThresholds.STANDARD_PP_MAX_DEG,
            thresholds.ppRightTolerancePct,
        )
        val avgPppLeftWarn = isArcOutOfStandardRange(
            ride?.pppLeft,
            WarningThresholds.STANDARD_PPP_MIN_DEG,
            WarningThresholds.STANDARD_PPP_MAX_DEG,
            thresholds.pppLeftTolerancePct,
        )
        val avgPppRightWarn = isArcOutOfStandardRange(
            ride?.pppRight,
            WarningThresholds.STANDARD_PPP_MIN_DEG,
            WarningThresholds.STANDARD_PPP_MAX_DEG,
            thresholds.pppRightTolerancePct,
        )

        val topLines = buildList {
            if (config.showNowPp) {
                val cL = if (ppLeftWarn) theme.warning else theme.phase
                val cR = if (ppRightWarn) theme.warning else theme.phase
                add(DualColLine("FP ${deg(nowSnap.ppLeft?.arc)}", "FP ${deg(nowSnap.ppRight?.arc)}", cL, cR, isSubRange = false))
                if (config.showNowPpRange) {
                    add(DualColLine(rangeParensText(nowSnap.ppLeft), rangeParensText(nowSnap.ppRight), cL, cR, isSubRange = true))
                }
            }
            if (config.showNowPpp) {
                val cL = if (pppLeftWarn) theme.warning else theme.peak
                val cR = if (pppRightWarn) theme.warning else theme.peak
                add(DualColLine("P ${deg(nowSnap.pppLeft?.arc)}", "P ${deg(nowSnap.pppRight?.arc)}", cL, cR, isSubRange = false))
                if (config.showNowPppRange) {
                    add(DualColLine(rangeParensText(nowSnap.pppLeft), rangeParensText(nowSnap.pppRight), cL, cR, isSubRange = true))
                }
            }
        }

        val botLines = buildList {
            if (config.showAvgPp) {
                val cL = if (avgPpLeftWarn) theme.warning else theme.avgPhase
                val cR = if (avgPpRightWarn) theme.warning else theme.avgPhase
                add(DualColLine("Med FP ${deg(ride?.ppLeft?.arc)}", "Med FP ${deg(ride?.ppRight?.arc)}", cL, cR, isSubRange = false))
                if (config.showAvgPpRange) {
                    add(DualColLine(rangeParensText(ride?.ppLeft), rangeParensText(ride?.ppRight), cL, cR, isSubRange = true))
                }
            }
            if (config.showAvgPpp) {
                val cL = if (avgPppLeftWarn) theme.warning else theme.avgPeak
                val cR = if (avgPppRightWarn) theme.warning else theme.avgPeak
                add(DualColLine("Med P ${deg(ride?.pppLeft?.arc)}", "Med P ${deg(ride?.pppRight?.arc)}", cL, cR, isSubRange = false))
                if (config.showAvgPppRange) {
                    add(DualColLine(rangeParensText(ride?.pppLeft), rangeParensText(ride?.pppRight), cL, cR, isSubRange = true))
                }
            }
        }

        val halfW = area.width() / 2f
        val colTextMaxW = max(24f, halfW * 0.90f)
        val cxL = area.left + halfW * 0.5f
        val cxR = area.left + halfW * 1.5f

        val nowMainSize = fitTextSize(
            desiredPx = textPx * 0.94f,
            minPx = 15f,
            text = "FP 188°",
            maxWidth = colTextMaxW,
            bold = true,
            condensed = false,
        )
        val nowSubSize = fitTextSize(
            desiredPx = nowMainSize * 0.85f,
            minPx = 13f,
            text = "(359°–199°)",
            maxWidth = colTextMaxW,
            bold = true,
            condensed = false,
        )

        val avgMainSize = fitTextSize(
            desiredPx = nowMainSize * 0.84f,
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

        fun drawLineList(
            lines: List<DualColLine>,
            startY: Float,
            mainSz: Float,
            subSz: Float,
            firstLineFactor: Float = 0.92f,
            subGapFactor: Float = 1.04f,
            mainGapFactor: Float = 1.24f,
        ) {
            var y = startY
            for (i in lines.indices) {
                val line = lines[i]
                val sz = if (line.isSubRange) subSz else mainSz
                y += if (i == 0) sz * firstLineFactor else sz * (if (line.isSubRange) subGapFactor else mainGapFactor)
                c.drawText(line.left, cxL, y, makeTextPaint(line.leftColor, sz, bold = true, condensed = false))
                c.drawText(line.right, cxR, y, makeTextPaint(line.rightColor, sz, bold = true, condensed = false))
            }
        }

        val topGapFromTitle = if (topLines.isNotEmpty()) max(6f, nowMainSize * 0.35f) else max(4f, textPx * 0.15f)
        val botMarginFromBottom = if (botLines.isNotEmpty()) max(10f, avgMainSize * 0.55f) else max(6f, textPx * 0.20f)

        val topTextH = heightOfLines(topLines, nowMainSize, nowSubSize)
        val botTextH = heightOfLines(botLines, avgMainSize, avgSubSize)

        val topGapToCrank = if (topLines.isNotEmpty()) max(4f, nowMainSize * 0.20f) else 0f
        val botGapToCrank = if (botLines.isNotEmpty()) max(4f, avgMainSize * 0.20f) else 0f

        val graphTop = area.top + topGapFromTitle + topTextH + topGapToCrank
        val graphBottom = area.bottom - botMarginFromBottom - botTextH - botGapToCrank
        val availH = graphBottom - graphTop
        val minMeaningfulRadius = min(halfW * 0.28f, textPx * 0.95f)
        val canDrawMeaningfulCranks = config.showCranks && availH >= minMeaningfulRadius * 2.1f

        if (!canDrawMeaningfulCranks) {
            val compactNowMain = fitTextSize(
                desiredPx = nowMainSize * 0.88f,
                minPx = 14f,
                text = "FP 188°",
                maxWidth = colTextMaxW,
                bold = true,
                condensed = false,
            )
            val compactNowSub = fitTextSize(
                desiredPx = compactNowMain * 0.82f,
                minPx = 12f,
                text = "(359°–199°)",
                maxWidth = colTextMaxW,
                bold = true,
                condensed = false,
            )
            val compactAvgMain = fitTextSize(
                desiredPx = compactNowMain * 0.82f,
                minPx = 13f,
                text = "Med FP 188°",
                maxWidth = colTextMaxW,
                bold = true,
                condensed = false,
            )
            val compactAvgSub = fitTextSize(
                desiredPx = compactAvgMain * 0.84f,
                minPx = 11f,
                text = "(359°–199°)",
                maxWidth = colTextMaxW,
                bold = true,
                condensed = false,
            )

            fun compactLinesHeight(lines: List<DualColLine>, mainSz: Float, subSz: Float): Float {
                if (lines.isEmpty()) return 0f
                var total = 0f
                for (i in lines.indices) {
                    val line = lines[i]
                    val sz = if (line.isSubRange) subSz else mainSz
                    total += if (i == 0) sz * 0.88f else sz * (if (line.isSubRange) 0.95f else 1.09f)
                }
                return total
            }

            val compactTopGap = if (topLines.isNotEmpty()) max(8f, compactNowMain * 0.42f) else max(4f, textPx * 0.15f)
            val compactBotPad = if (botLines.isNotEmpty()) max(12f, compactAvgMain * 0.68f) else max(4f, textPx * 0.15f)
            val compactTopH = compactLinesHeight(topLines, compactNowMain, compactNowSub)
            val compactBotH = compactLinesHeight(botLines, compactAvgMain, compactAvgSub)

            val topBlockTop = area.top + compactTopGap
            val topBlockBottom = topBlockTop + compactTopH
            val botBlockBottom = area.bottom - compactBotPad
            val botBlockTop = botBlockBottom - compactBotH

            val hasBothBlocks = topLines.isNotEmpty() && botLines.isNotEmpty()
            if (hasBothBlocks) {
                val minDividerPad = max(4f, compactNowSub * 0.30f)
                val midY = ((topBlockBottom + botBlockTop) * 0.5f).coerceIn(
                    topBlockBottom + minDividerPad,
                    botBlockTop - minDividerPad,
                )
                val linePadX = area.width() * 0.10f
                val dividerPaint = makeStrokePaint(theme.grid, 1.2f).apply {
                    alpha = 185
                }
                c.drawLine(
                    area.left + linePadX,
                    midY,
                    area.right - linePadX,
                    midY,
                    dividerPaint,
                )
            }

            if (topLines.isNotEmpty()) {
                drawLineList(
                    lines = topLines,
                    startY = topBlockTop,
                    mainSz = compactNowMain,
                    subSz = compactNowSub,
                    firstLineFactor = 0.88f,
                    subGapFactor = 0.95f,
                    mainGapFactor = 1.09f,
                )
            }
            if (botLines.isNotEmpty()) {
                drawLineList(
                    lines = botLines,
                    startY = botBlockTop,
                    mainSz = compactAvgMain,
                    subSz = compactAvgSub,
                    firstLineFactor = 0.88f,
                    subGapFactor = 0.95f,
                    mainGapFactor = 1.09f,
                )
            }
            return
        }

        // Tope de radio lateral/central para que siempre quede margen de aire a ambos lados y entre I y D.
        val sideMargin = max(6f, halfW * 0.08f)
        val maxRadiusByWidth = max(minMeaningfulRadius, halfW - sideMargin)
        val r = max(minMeaningfulRadius, min(maxRadiusByWidth, min(halfW * 0.41f, availH * 0.48f)))
        val desiredGraphSpan = r * 2.08f
        val extraSpan = max(0f, availH - desiredGraphSpan)
        val hasTop = topLines.isNotEmpty()
        val hasBot = botLines.isNotEmpty()

        val topStartY = when {
            hasTop && hasBot -> area.top + topGapFromTitle + extraSpan * 0.22f
            hasTop -> area.top + topGapFromTitle + extraSpan * 0.30f
            else -> area.top + topGapFromTitle
        }
        val botStartY = when {
            hasTop && hasBot -> area.bottom - botMarginFromBottom - botTextH - extraSpan * 0.22f
            hasBot -> area.bottom - botMarginFromBottom - botTextH - extraSpan * 0.30f
            else -> area.bottom - botMarginFromBottom - botTextH
        }

        val effectiveGraphTop = if (hasTop) topStartY + topTextH + topGapToCrank else area.top + topGapFromTitle
        val effectiveGraphBottom = if (hasBot) botStartY - botGapToCrank else area.bottom - botMarginFromBottom
        val cy = (effectiveGraphTop + effectiveGraphBottom) * 0.5f

        if (hasTop) {
            drawLineList(topLines, topStartY, nowMainSize, nowSubSize)
        }

        drawSingleCrankSlot(
            c, area.left, effectiveGraphTop, halfW, max(12f, effectiveGraphBottom - effectiveGraphTop), cxL, cy, r, nowSnap.ppLeft, nowSnap.pppLeft, "I", theme, textPx,
            showAngles = false, ppWarning = ppLeftWarn, pppWarning = pppLeftWarn,
        )
        drawSingleCrankSlot(
            c, area.left + halfW, effectiveGraphTop, halfW, max(12f, effectiveGraphBottom - effectiveGraphTop), cxR, cy, r, nowSnap.ppRight, nowSnap.pppRight, "D", theme, textPx,
            showAngles = false, ppWarning = ppRightWarn, pppWarning = pppRightWarn,
        )

        if (hasBot) {
            drawLineList(botLines, botStartY, avgMainSize, avgSubSize)
        }
    }

    /**
     * Plataforma del pedal vista desde arriba con el punto de apoyo (PCO) instantáneo.
     * Etiquetas superiores muy próximas al gráfico sin tocarlo, textos inferiores separados del gráfico
     * con margen de respiro respecto al borde inferior y colores diferenciados entre instante y media.
     */
    fun drawPedal(
        c: Canvas,
        rect: RectF,
        pcoMm: Double?,
        isLeft: Boolean,
        theme: Theme,
        textPx: Float,
        hist: IntArray? = null,
        label: String = if (isLeft) "IZQ" else "DER",
        avgMm: Double? = null,
        pcoMaxMm: Int = WarningThresholds.DEFAULT_PCO_MAX_MM,
    ) {
        val showDualLines = avgMm != null
        val colW = max(24f, rect.width() * 0.90f)
        val nowStr = mmText(pcoMm)
        val avgStr = avgMm?.let { "Med ${mmText(it)}" } ?: ""
        val h = rect.height()

        val labelSize = fitTextSize(
            desiredPx = min(textPx * 0.54f, h * 0.12f),
            minPx = 10f,
            text = "EXT",
            maxWidth = colW * 0.34f,
            bold = true,
            condensed = false,
        )
        val valueBaseSize = fitTextSize(
            desiredPx = if (showDualLines) min(textPx * 0.84f, h * 0.19f) else min(textPx * 0.86f, h * 0.24f),
            minPx = 12f,
            text = nowStr,
            maxWidth = colW,
            bold = true,
            condensed = false,
        )
        val avgSize = if (showDualLines) {
            fitTextSize(
                desiredPx = min(valueBaseSize * 0.76f, h * 0.145f),
                minPx = 10f,
                text = avgStr,
                maxWidth = colW,
                bold = true,
                condensed = false,
            )
        } else 0f

        val topPad = max(6f, labelSize * 0.42f)
        val botPad = max(16f, avgSize * 1.05f)

        val compactPedalH = max(12f, min(h * 0.15f, valueBaseSize * 0.78f))
        val textBlockH = if (showDualLines) {
            valueBaseSize + avgSize * 1.15f
        } else {
            valueBaseSize
        }

        val gapPedalToText = max(9f, valueBaseSize * 0.42f)
        val minTopForBody = rect.top + topPad + labelSize * 1.25f + 2f
        val maxBottomForBody = rect.bottom - botPad - textBlockH - gapPedalToText

        val bodyBottom = max(minTopForBody + 10f, maxBottomForBody)
        val bodyTop = max(minTopForBody, bodyBottom - compactPedalH)

        val topLabelY = bodyTop - max(2.5f, labelSize * 0.18f)

        val body = RectF(
            rect.left + rect.width() * 0.05f,
            bodyTop,
            rect.right - rect.width() * 0.05f,
            max(bodyTop + 10f, bodyBottom),
        )
        if (body.height() < 6f || body.width() < 24f) return

        val nowOutOfRange = isPcoOutOfRange(pcoMm, pcoMaxMm)
        val avgOutOfRange = isPcoOutOfRange(avgMm, pcoMaxMm)

        val half = body.width() * 0.46f
        val scale = half / PCO_RANGE_MM
        fun xFor(mm: Double): Float {
            val outward = if (isLeft) -1f else 1f
            val clamped = mm.coerceIn(-PCO_RANGE_MM.toDouble(), PCO_RANGE_MM.toDouble())
            return body.centerX() + outward * (clamped * scale).toFloat()
        }

        val radius = min(body.height() * 0.32f, body.width() * 0.14f)
        c.drawRoundRect(body, radius, radius, makeFillPaint(theme.surface))

        if (nowOutOfRange && pcoMm != null) {
            val xDot = xFor(pcoMm)
            val strokeInset = max(1.8f, body.height() * 0.06f) * 0.5f
            val leftBound = body.left + strokeInset
            val rightBound = body.right - strokeInset
            val topBound = body.top + strokeInset
            val botBound = body.bottom - strokeInset
            val centerX = body.centerX()
            val warnRect = if (xDot >= centerX) {
                RectF(centerX, topBound, xDot.coerceIn(centerX, rightBound), botBound)
            } else {
                RectF(xDot.coerceIn(leftBound, centerX), topBound, centerX, botBound)
            }
            if (warnRect.width() > 0.5f && warnRect.height() > 0.5f) {
                c.save()
                c.clipRect(leftBound, topBound, rightBound, botBound)
                c.drawRect(warnRect, makeFillPaint(theme.warning, alpha = 125))
                c.restore()
            }
        }

        c.drawRoundRect(
            body,
            radius,
            radius,
            makeStrokePaint(theme.grid, max(1.8f, body.height() * 0.06f)),
        )

        c.drawLine(
            body.centerX(),
            body.top + 2f,
            body.centerX(),
            body.bottom - 2f,
            makeStrokePaint(theme.quiet, max(1.4f, body.height() * 0.045f), dashed = true),
        )

        val outsideLeft = isLeft
        val leftTag = if (outsideLeft) "EXT" else "INT"
        val rightTag = if (outsideLeft) "INT" else "EXT"

        c.drawText(
            leftTag,
            body.left + 2f,
            topLabelY,
            makeTextPaint(theme.quiet, labelSize, bold = true, condensed = false, align = Paint.Align.LEFT),
        )
        c.drawText(
            rightTag,
            body.right - 2f,
            topLabelY,
            makeTextPaint(theme.quiet, labelSize, bold = true, condensed = false, align = Paint.Align.RIGHT),
        )
        c.drawText(
            label,
            body.centerX(),
            topLabelY,
            makeTextPaint(theme.quiet, labelSize, bold = true, condensed = false, align = Paint.Align.CENTER),
        )

        if (hist != null) {
            val maxBin = hist.maxOrNull()?.takeIf { it > 0 }
            if (maxBin != null) {
                val barPaint = makeFillPaint(theme.pcoNeg, alpha = 115)
                val bw = max(1.5f, scale * 0.85f)
                for (i in hist.indices) {
                    val count = hist[i]
                    if (count == 0) continue
                    val mm = (i - 20).toDouble()
                    val x = xFor(mm)
                    val barH = body.height() * 0.78f * count / maxBin
                    c.drawRect(
                        x - bw / 2f,
                        body.centerY() - barH / 2f,
                        x + bw / 2f,
                        body.centerY() + barH / 2f,
                        barPaint,
                    )
                }
            }
        }

        if (pcoMm != null) {
            val x = xFor(pcoMm)
            val rDot = max(5f, min(body.height() * 0.34f, 9f))
            val dotColor = when {
                nowOutOfRange -> theme.warning
                pcoMm > 0.0 -> theme.pcoPos
                pcoMm < 0.0 -> theme.pcoNeg
                else -> theme.text
            }
            c.drawCircle(x, body.centerY(), rDot, makeFillPaint(dotColor))
            c.drawCircle(
                x,
                body.centerY(),
                rDot,
                makeStrokePaint(theme.background, max(1.6f, rDot * 0.28f)),
            )
        }

        val valueColor = when {
            pcoMm == null -> theme.quiet
            nowOutOfRange -> theme.warning
            pcoMm > 0.0 -> theme.pcoPos
            pcoMm < 0.0 -> theme.pcoNeg
            else -> theme.text
        }
        val avgColor = if (avgOutOfRange) theme.warning else theme.phase

        val nowY = body.bottom + gapPedalToText + valueBaseSize * 0.90f
        val avgY = nowY + avgSize * 1.15f

        c.drawText(
            nowStr,
            body.centerX(),
            nowY,
            makeTextPaint(valueColor, valueBaseSize, bold = true, condensed = false, align = Paint.Align.CENTER),
        )

        if (showDualLines) {
            c.drawText(
                avgStr,
                body.centerX(),
                avgY,
                makeTextPaint(avgColor, avgSize, bold = true, condensed = false, align = Paint.Align.CENTER),
            )
        }
    }

    /**
     * Silueta minimalista de ciclista sobre bicicleta de carretera (manillar curvo, ruedas, cuadro
     * y postura sentada o levantada sobre los pedales).
     */
    private fun drawRoadCyclistIcon(
        c: Canvas,
        iconRect: RectF,
        standing: Boolean,
        color: Int,
        gridColor: Int,
    ) {
        val w = iconRect.width()
        val h = iconRect.height()
        if (w < 10f || h < 10f) return

        val baseY = iconRect.bottom - h * 0.08f
        val wheelR = min(w * 0.17f, h * 0.24f)
        val rearX = iconRect.left + w * 0.18f + wheelR * 0.35f
        val frontX = iconRect.right - w * 0.18f - wheelR * 0.35f
        val wheelCy = baseY - wheelR

        val strokeW = max(1.6f, min(w, h) * 0.06f)
        val wheelPaint = makeStrokePaint(gridColor, strokeW * 0.9f)
        val bikePaint = makeStrokePaint(color, strokeW * 1.05f)
        val riderPaint = makeStrokePaint(color, strokeW * 1.25f)
        val headFill = makeFillPaint(color)

        // Ruedas trasera y delantera
        c.drawCircle(rearX, wheelCy, wheelR, wheelPaint)
        c.drawCircle(frontX, wheelCy, wheelR, wheelPaint)

        // Eje de pedalier y cuadro de carretera
        val bbX = (rearX + frontX) * 0.52f
        val bbY = wheelCy + wheelR * 0.08f
        val seatPostTopX = rearX + (frontX - rearX) * 0.28f
        val seatPostTopY = wheelCy - wheelR * 1.55f
        val headTubeTopX = frontX - (frontX - rearX) * 0.16f
        val headTubeTopY = wheelCy - wheelR * 1.65f

        val framePath = Path().apply {
            moveTo(rearX, wheelCy)
            lineTo(bbX, bbY)
            lineTo(seatPostTopX, seatPostTopY)
            lineTo(headTubeTopX, headTubeTopY)
            lineTo(frontX, wheelCy)
            moveTo(seatPostTopX, seatPostTopY)
            lineTo(bbX, bbY)
        }
        c.drawPath(framePath, bikePaint)

        // Sillín y manillar drop de carretera
        c.drawLine(seatPostTopX - w * 0.055f, seatPostTopY, seatPostTopX + w * 0.055f, seatPostTopY, bikePaint)
        val dropPath = Path().apply {
            moveTo(headTubeTopX, headTubeTopY)
            lineTo(headTubeTopX + w * 0.055f, headTubeTopY - h * 0.03f)
            quadTo(
                headTubeTopX + w * 0.12f,
                headTubeTopY + h * 0.06f,
                headTubeTopX + w * 0.045f,
                headTubeTopY + h * 0.14f,
            )
        }
        c.drawPath(dropPath, bikePaint)

        // Ciclista: sentado sobre el sillín o levantado hacia delante sobre los pedales
        val hipX = if (standing) seatPostTopX + w * 0.06f else seatPostTopX - w * 0.02f
        val hipY = if (standing) seatPostTopY - h * 0.14f else seatPostTopY - h * 0.05f
        val shoulderX = if (standing) headTubeTopX - w * 0.03f else headTubeTopX - w * 0.07f
        val shoulderY = if (standing) headTubeTopY - h * 0.20f else headTubeTopY - h * 0.17f
        val headR = max(2.6f, min(w, h) * 0.09f)
        val headX = shoulderX + w * 0.04f
        val headY = shoulderY - headR * 1.25f
        val handX = headTubeTopX + w * 0.045f
        val handY = headTubeTopY + h * 0.02f
        val footX = if (standing) bbX + w * 0.04f else bbX - w * 0.03f
        val footY = if (standing) bbY + wheelR * 0.28f else bbY + wheelR * 0.12f
        val kneeX = (hipX + footX) * 0.5f + w * 0.06f
        val kneeY = (hipY + footY) * 0.5f - h * 0.02f

        c.drawCircle(headX, headY, headR, headFill)
        val bodyPath = Path().apply {
            moveTo(hipX, hipY)
            lineTo(shoulderX, shoulderY)
            lineTo(handX, handY)
            moveTo(hipX, hipY)
            lineTo(kneeX, kneeY)
            lineTo(footX, footY)
        }
        c.drawPath(bodyPath, riderPaint)
    }

    fun drawPosition(c: Canvas, rect: RectF, position: RiderPosition?, ride: SegmentSummary?, theme: Theme, textPx: Float) {
        if (rect.width() <= 8f || rect.height() <= 8f) return
        val standing = position?.isStanding == true
        val postureColor = when {
            position == null -> theme.quiet
            standing -> theme.standing
            else -> theme.seated
        }
        val postureWord = when (position) {
            null -> "—"
            RiderPosition.SEATED, RiderPosition.TRANSITION_TO_SEATED -> "SENTADO"
            RiderPosition.STANDING, RiderPosition.TRANSITION_TO_STANDING -> "DE PIE"
        }

        val seatedSec = max(0, ride?.seatedS ?: 0)
        val standingSec = max(0, ride?.standingS ?: 0)
        val totalSec = seatedSec + standingSec
        val hasSessionData = ride != null && totalSec > 0

        val seatedPct = if (hasSessionData) {
            val rawStand = ride?.standingPct ?: ((standingSec.toDouble() * 100.0) / totalSec)
            (100.0 - rawStand).coerceIn(0.0, 100.0)
        } else 0.0
        val standingPct = if (hasSessionData) {
            (100.0 - seatedPct).coerceIn(0.0, 100.0)
        } else 0.0

        val padX = max(6f, rect.width() * 0.04f)
        val contentW = max(24f, rect.width() - padX * 2f)
        val h = rect.height()
        val compactBox = h < textPx * 5.2f

        // Franja superior de dos líneas de alto: postura a la izquierda/centro y bicicleta a la derecha
        val postureSize = fitTextSize(
            desiredPx = min(h * 0.18f, max(13f, textPx * 0.66f)),
            minPx = 11.5f,
            text = postureWord,
            maxWidth = contentW * 0.68f,
            bold = true,
            condensed = false,
        )
        val twoLineBandH = max(postureSize * 1.85f, min(h * 0.28f, if (compactBox) 42f else 56f))
        val iconH = min(twoLineBandH * 0.78f, if (compactBox) 30f else 44f)
        val iconW = min(contentW * 0.27f, iconH * 1.42f)

        // Barra única de reparto acumulado (Sentado vs. De pie) con margen claro bajo la franja de dos líneas
        val barH = if (hasSessionData) max(7f, min(if (compactBox) 10f else 14f, h * 0.082f)) else 0f
        val barGapTop = if (compactBox) max(6f, h * 0.035f) else max(5f, h * 0.025f)
        val barGapBot = if (hasSessionData) {
            if (compactBox) max(3f, h * 0.018f) else max(4f, h * 0.03f)
        } else 0f

        // Bloque inferior de métricas adaptado a cajas compactas o amplias sin perder la línea inferior
        val topPad = if (compactBox) max(2f, h * 0.012f) else max(4f, h * 0.025f)
        val botPad = if (compactBox) max(2f, h * 0.012f) else max(3f, h * 0.02f)
        val metricsAreaH = max(28f, h - (topPad + twoLineBandH + barGapTop + barH + barGapBot + botPad))
        val colGap = max(6f, contentW * 0.03f)
        val colW = (contentW - colGap) * 0.5f

        val seatedTimeStr = if (hasSessionData) readableDuration(seatedSec) else "—"
        val standingTimeStr = if (hasSessionData) readableDuration(standingSec) else "—"
        val seatedSubStr = if (hasSessionData) {
            String.format(Locale.US, "%.0f%% tiempo", seatedPct)
        } else {
            "Sin datos"
        }
        val standCount = ride?.standCount ?: 0
        val vecesWord = if (standCount == 1) "vez" else "veces"
        val standingSubStr = if (hasSessionData) {
            String.format(Locale.US, "%.0f%% · %d %s", standingPct, standCount, vecesWord)
        } else {
            "0 veces"
        }

        val colTitleSize = fitTextSize(
            desiredPx = min(metricsAreaH * 0.25f, max(10.5f, textPx * 0.54f)),
            minPx = 9.5f,
            text = "SENTADO",
            maxWidth = colW * 0.96f,
            bold = true,
            condensed = false,
        )
        val timeValueSize = fitTextSize(
            desiredPx = min(metricsAreaH * 0.40f, max(13f, textPx * 0.84f)),
            minPx = 11f,
            text = "52m 10s",
            maxWidth = colW * 0.96f,
            bold = true,
            condensed = false,
        )
        val subMetricSize = fitTextSize(
            desiredPx = min(metricsAreaH * 0.25f, max(10.5f, textPx * 0.54f)),
            minPx = 9f,
            text = standingSubStr,
            maxWidth = colW * 0.98f,
            bold = true,
            condensed = true,
        )

        c.save()
        c.clipRect(rect)

        var cursorY = rect.top + topPad

        // 1. Franja de dos líneas: postura actual y bicicleta enmarcada a la derecha
        val bandRect = RectF(rect.left + padX, cursorY, rect.right - padX, cursorY + twoLineBandH)
        val textZoneRight = bandRect.right - iconW - max(6f, contentW * 0.02f)
        val textZoneCenterX = (bandRect.left + textZoneRight) * 0.5f
        val wordY = bandRect.centerY() + postureSize * 0.35f
        c.drawText(
            postureWord,
            textZoneCenterX,
            wordY,
            makeTextPaint(postureColor, postureSize, bold = true, condensed = false, align = Paint.Align.CENTER),
        )
        val iconRect = RectF(
            bandRect.right - iconW,
            bandRect.centerY() - iconH * 0.5f,
            bandRect.right,
            bandRect.centerY() + iconH * 0.5f,
        )
        drawRoadCyclistIcon(c, iconRect, standing = standing, color = postureColor, gridColor = theme.grid)
        cursorY += twoLineBandH + barGapTop

        // 2. Barra única de proporción acumulada (Sentado en theme.seated / De pie en theme.standing)
        if (hasSessionData && barH > 0f) {
            val barRect = RectF(rect.left + padX, cursorY, rect.right - padX, cursorY + barH)
            val cornerR = barH * 0.45f
            c.drawRoundRect(barRect, cornerR, cornerR, makeFillPaint(theme.surface))

            val seatedRatio = (seatedPct / 100.0).toFloat().coerceIn(0f, 1f)
            val standingRatio = (standingPct / 100.0).toFloat().coerceIn(0f, 1f)
            val seatedW = barRect.width() * seatedRatio
            val standingW = barRect.width() * standingRatio

            val clipPath = Path().apply {
                addRoundRect(barRect, cornerR, cornerR, Path.Direction.CW)
            }
            c.save()
            c.clipPath(clipPath)
            if (seatedW > 0.5f) {
                c.drawRect(
                    RectF(barRect.left, barRect.top, barRect.left + seatedW, barRect.bottom),
                    makeFillPaint(theme.seated, alpha = 230),
                )
            }
            if (standingW > 0.5f) {
                c.drawRect(
                    RectF(barRect.right - standingW, barRect.top, barRect.right, barRect.bottom),
                    makeFillPaint(theme.standing, alpha = 230),
                )
            }
            c.restore()

            c.drawRoundRect(barRect, cornerR, cornerR, makeStrokePaint(theme.grid, 1.3f))
            cursorY = barRect.bottom + barGapBot
        }

        // 3. Columnas Sentado / De pie distribuidas dinámicamente en el alto restante para que nada se pierda
        val leftCenterX = rect.left + padX + colW * 0.5f
        val rightCenterX = rect.right - padX - colW * 0.5f
        val sepX = leftCenterX + colW * 0.5f + colGap * 0.5f

        val availMetricsH = max(24f, rect.bottom - botPad - cursorY)
        val rawBlockH = colTitleSize + timeValueSize + subMetricSize
        val interGap = max(1f, (availMetricsH - rawBlockH) * (if (compactBox) 0.22f else 0.35f))

        val rowTitleY = cursorY + colTitleSize * 0.88f
        val rowTimeY = rowTitleY + interGap + timeValueSize * 0.90f
        val rowSubY = min(rect.bottom - botPad, rowTimeY + interGap + subMetricSize * 0.90f)

        c.drawText(
            "SENTADO",
            leftCenterX,
            rowTitleY,
            makeTextPaint(theme.seated, colTitleSize, bold = true, condensed = false, align = Paint.Align.CENTER),
        )
        c.drawText(
            "DE PIE",
            rightCenterX,
            rowTitleY,
            makeTextPaint(theme.standing, colTitleSize, bold = true, condensed = false, align = Paint.Align.CENTER),
        )

        c.drawLine(
            sepX,
            rowTitleY - colTitleSize * 0.72f,
            sepX,
            min(rect.bottom - botPad, rowSubY + subMetricSize * 0.15f),
            makeStrokePaint(theme.grid, 1.1f).apply { alpha = 150 },
        )

        c.drawText(
            seatedTimeStr,
            leftCenterX,
            rowTimeY,
            makeTextPaint(theme.text, timeValueSize, bold = true, condensed = false, align = Paint.Align.CENTER),
        )
        c.drawText(
            standingTimeStr,
            rightCenterX,
            rowTimeY,
            makeTextPaint(theme.text, timeValueSize, bold = true, condensed = false, align = Paint.Align.CENTER),
        )

        c.drawText(
            seatedSubStr,
            leftCenterX,
            rowSubY,
            makeTextPaint(theme.quiet, subMetricSize, bold = true, condensed = true, align = Paint.Align.CENTER),
        )
        c.drawText(
            standingSubStr,
            rightCenterX,
            rowSubY,
            makeTextPaint(theme.quiet, subMetricSize, bold = true, condensed = true, align = Paint.Align.CENTER),
        )

        c.restore()
    }

    fun drawMessage(c: Canvas, rect: RectF, message: String, theme: Theme, textPx: Float, color: Int = theme.quiet) {
        if (rect.width() <= 12f || rect.height() <= 12f) return
        val maxLineW = max(16f, rect.width() * 0.88f)
        val maxCap = max(12f, min(rect.height() * 0.18f, rect.width() * 0.11f))
        var baseSize = max(11f, min(maxCap, textPx * 0.42f))

        val words = message.split(" ")
        val longestWord = words.maxByOrNull { it.length } ?: message
        baseSize = fitTextSize(
            desiredPx = baseSize,
            minPx = 10f,
            text = longestWord,
            maxWidth = maxLineW,
            bold = true,
            condensed = true,
        )

        var lines = emptyList<String>()
        while (baseSize >= 10f) {
            val measureP = makeTextPaint(color, baseSize, bold = true, condensed = true, align = Paint.Align.CENTER)
            val built = mutableListOf<String>()
            var cur = ""
            for (w in words) {
                val t = if (cur.isEmpty()) w else "$cur $w"
                if (measureP.measureText(t) > maxLineW && cur.isNotEmpty()) {
                    built += cur
                    cur = w
                } else {
                    cur = t
                }
            }
            if (cur.isNotEmpty()) built += cur

            val lh = baseSize * 1.22f
            if (built.size * lh <= rect.height() * 0.90f || baseSize <= 10f) {
                lines = built
                break
            }
            baseSize *= 0.92f
        }

        c.save()
        c.clipRect(rect)
        val p = makeTextPaint(color, baseSize, bold = true, condensed = true, align = Paint.Align.CENTER)
        val lh = baseSize * 1.22f
        var y = rect.centerY() - ((lines.size - 1) * lh) * 0.5f + baseSize * 0.35f
        for (l in lines) {
            c.drawText(l, rect.centerX(), y, p)
            y += lh
        }
        c.restore()
    }

    private fun title(c: Canvas, text: String, shortText: String, w: Float, theme: Theme, textPx: Float): Float {
        val baseSize = max(11f, min(textPx * 0.58f, w * 0.088f))
        val maxW = w * 0.94f
        val fullPaint = makeTextPaint(theme.quiet, baseSize, bold = true, condensed = false, align = Paint.Align.LEFT)
        val chosen = if (fullPaint.measureText(text) <= maxW) text else shortText
        val p = makeTextPaint(theme.quiet, baseSize, bold = true, condensed = false, align = Paint.Align.LEFT)
        while (p.measureText(chosen) > maxW && p.textSize > 10f) {
            p.textSize *= 0.92f
        }
        c.drawText(chosen, w * 0.03f, p.textSize * 1.15f, p)
        return p.textSize * 1.35f
    }

    fun renderField(
        kind: FieldKind,
        state: LiveState,
        widthPx: Int,
        heightPx: Int,
        textPx: Float,
        night: Boolean,
        phaseConfig: PhaseDisplayConfig = PhaseDisplayConfig(),
        thresholds: WarningThresholds = WarningThresholds(),
    ): Bitmap {
        val w0 = max(40, widthPx)
        val h0 = max(30, heightPx)
        val s = min(1.0, sqrt(MAX_PIXELS.toDouble() / (w0.toDouble() * h0))).toFloat()
        val bmp = Bitmap.createBitmap(max(1, (w0 * s).toInt()), max(1, (h0 * s).toInt()), Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        val theme = Theme(night)
        c.drawColor(theme.background)
        c.scale(s, s)
        drawFieldContent(c, kind, state, w0.toFloat(), h0.toFloat(), textPx, theme, phaseConfig, thresholds)
        return bmp
    }

    fun drawFieldContent(
        c: Canvas,
        kind: FieldKind,
        state: LiveState,
        w: Float,
        h: Float,
        textPx: Float,
        theme: Theme,
        phaseConfig: PhaseDisplayConfig = PhaseDisplayConfig(),
        thresholds: WarningThresholds = WarningThresholds(),
    ) {
        val (titleText, shortTitle) = when (kind) {
            FieldKind.FULL -> "DINÁMICAS" to "DINÁMICAS"
            FieldKind.PHASE -> "FASE DE POTENCIA" to "FASE POT."
            FieldKind.PCO -> "PCO" to "PCO"
            FieldKind.POSITION -> "POSICIÓN" to "POSICIÓN"
        }
        val top = title(c, titleText, shortTitle, w, theme, textPx)
        val area = RectF(0f, top, w, h)
        val msg = statusMessage(state.status)
        if (msg != null) {
            drawMessage(
                c,
                area,
                msg,
                theme,
                textPx,
                if (state.status == AntLinkStatus.NO_CHANNEL) theme.warning else theme.quiet,
            )
            return
        }
        val nowSnap: Snapshot = state.now
        when (kind) {
            FieldKind.PHASE -> drawPhaseField(c, area, state, theme, textPx, phaseConfig, thresholds)
            FieldKind.PCO -> drawPedalPair(
                c,
                area,
                nowSnap.pcoLeftMm?.toDouble(),
                nowSnap.pcoRightMm?.toDouble(),
                theme,
                textPx,
                avgLeft = state.ride?.pcoLeft,
                avgRight = state.ride?.pcoRight,
                pcoLeftMaxMm = thresholds.pcoLeftMaxMm,
                pcoRightMaxMm = thresholds.pcoRightMaxMm,
            )
            FieldKind.POSITION -> drawPosition(c, area, nowSnap.position, state.ride, theme, textPx)
            FieldKind.FULL -> drawFull(c, area, nowSnap, theme, textPx, thresholds)
        }
    }

    fun drawCrankPair(
        c: Canvas,
        area: RectF,
        data: Snapshot,
        theme: Theme,
        textPx: Float,
        showAngles: Boolean = true,
        thresholds: WarningThresholds = WarningThresholds(),
    ) {
        val ppLeftWarn = isArcOutOfStandardRange(
            data.ppLeft,
            WarningThresholds.STANDARD_PP_MIN_DEG,
            WarningThresholds.STANDARD_PP_MAX_DEG,
            thresholds.ppLeftTolerancePct,
        )
        val ppRightWarn = isArcOutOfStandardRange(
            data.ppRight,
            WarningThresholds.STANDARD_PP_MIN_DEG,
            WarningThresholds.STANDARD_PP_MAX_DEG,
            thresholds.ppRightTolerancePct,
        )
        val pppLeftWarn = isArcOutOfStandardRange(
            data.pppLeft,
            WarningThresholds.STANDARD_PPP_MIN_DEG,
            WarningThresholds.STANDARD_PPP_MAX_DEG,
            thresholds.pppLeftTolerancePct,
        )
        val pppRightWarn = isArcOutOfStandardRange(
            data.pppRight,
            WarningThresholds.STANDARD_PPP_MIN_DEG,
            WarningThresholds.STANDARD_PPP_MAX_DEG,
            thresholds.pppRightTolerancePct,
        )

        val textBlock = if (showAngles) textPx * 0.82f * 1.12f + textPx * 0.68f * 1.18f + 4f else 0f
        val halfW = area.width() / 2f
        val availH = max(14f, area.height() - textBlock)
        val r = max(10f, min(halfW * 0.35f, availH * 0.43f))
        val cy = max(area.top + r + 3f, area.top + availH * 0.50f)

        drawSingleCrankSlot(
            c, area.left, area.top, halfW, area.height(), area.left + halfW * 0.5f, cy, r, data.ppLeft, data.pppLeft, "I", theme, textPx,
            showAngles, ppWarning = ppLeftWarn, pppWarning = pppLeftWarn,
        )
        drawSingleCrankSlot(
            c, area.left + halfW, area.top, halfW, area.height(), area.left + halfW * 1.5f, cy, r, data.ppRight, data.pppRight, "D", theme, textPx,
            showAngles, ppWarning = ppRightWarn, pppWarning = pppRightWarn,
        )
    }

    private fun drawSingleCrankSlot(
        c: Canvas,
        slotLeft: Float,
        slotTop: Float,
        slotW: Float,
        slotH: Float,
        cx: Float,
        cy: Float,
        r: Float,
        pp: Angles?,
        ppp: Angles?,
        label: String,
        theme: Theme,
        textPx: Float,
        showAngles: Boolean,
        ppWarning: Boolean = false,
        pppWarning: Boolean = false,
    ) {
        c.save()
        c.clipRect(slotLeft, slotTop, slotLeft + slotW, slotTop + slotH)
        drawCrank(c, cx, cy, r, pp, ppp, label, theme, textPx, showAngles, slotW * 0.92f, ppWarning, pppWarning)
        c.restore()
    }

    fun drawPedalPair(
        c: Canvas,
        area: RectF,
        left: Double?,
        right: Double?,
        theme: Theme,
        textPx: Float,
        histL: IntArray? = null,
        histR: IntArray? = null,
        avgLeft: Double? = null,
        avgRight: Double? = null,
        pcoLeftMaxMm: Int = WarningThresholds.DEFAULT_PCO_MAX_MM,
        pcoRightMaxMm: Int = WarningThresholds.DEFAULT_PCO_MAX_MM,
    ) {
        val halfW = area.width() / 2f
        val pad = halfW * 0.03f
        drawPedal(c, RectF(area.left + pad, area.top, area.left + halfW - pad, area.bottom), left, true, theme, textPx, histL, avgMm = avgLeft, pcoMaxMm = pcoLeftMaxMm)
        drawPedal(c, RectF(area.left + halfW + pad, area.top, area.right - pad, area.bottom), right, false, theme, textPx, histR, avgMm = avgRight, pcoMaxMm = pcoRightMaxMm)
    }

    private fun drawFull(
        c: Canvas,
        area: RectF,
        data: Snapshot,
        theme: Theme,
        textPx: Float,
        thresholds: WarningThresholds = WarningThresholds(),
    ) {
        val h = area.height()
        if (h < textPx * 4.5f) {
            drawCrankPair(c, area, data, theme, textPx, showAngles = false, thresholds = thresholds)
            return
        }
        val crankH = h * 0.58f
        val pedalH = h * 0.36f
        val crankArea = RectF(area.left, area.top, area.right, area.top + crankH)
        val pedalArea = RectF(area.left, crankArea.bottom + h * 0.02f, area.right, crankArea.bottom + h * 0.02f + pedalH)

        drawCrankPair(c, crankArea, data, theme, textPx, thresholds = thresholds)
        drawPedalPair(
            c,
            pedalArea,
            data.pcoLeftMm?.toDouble(),
            data.pcoRightMm?.toDouble(),
            theme,
            textPx * 0.85f,
            pcoLeftMaxMm = thresholds.pcoLeftMaxMm,
            pcoRightMaxMm = thresholds.pcoRightMaxMm,
        )
    }

    /** Rango de PCO representado a cada lado del centro, en mm. */
    const val PCO_RANGE_MM = 15f
}