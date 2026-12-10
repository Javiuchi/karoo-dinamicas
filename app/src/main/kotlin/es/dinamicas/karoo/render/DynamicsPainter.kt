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
    val surface = if (night) Color.rgb(18, 21, 26) else Color.rgb(245, 247, 250)
    val text = if (night) Color.rgb(244, 246, 248) else Color.rgb(15, 18, 22)
    val quiet = if (night) Color.rgb(156, 164, 176) else Color.rgb(88, 98, 110)
    val grid = if (night) Color.rgb(66, 72, 82) else Color.rgb(200, 208, 216)
    val phase = if (night) Color.rgb(56, 212, 235) else Color.rgb(8, 136, 168)
    val peak = if (night) Color.rgb(255, 168, 52) else Color.rgb(224, 108, 12)
    val standing = peak
    val seated = phase
    val warning = if (night) Color.rgb(255, 112, 112) else Color.rgb(185, 28, 28)
}

enum class FieldKind { FULL, PHASE, PCO, POSITION }

enum class BottomMetricMode { PCO, POSITION; fun next(): BottomMetricMode = if (this == PCO) POSITION else PCO }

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
        val trackW = max(1.5f, safeR * 0.10f)
        c.drawCircle(cx, cy, safeR, makeStrokePaint(theme.grid, trackW))

        val ri = safeR * 0.68f
        val innerTrackW = max(1.5f, safeR * 0.08f)
        c.drawCircle(cx, cy, ri, makeStrokePaint(theme.grid, innerTrackW))

        // Marcas cardinales contenidas estrictamente dentro del radio exterior
        for (a in 0 until 360 step 90) {
            val rad = Math.toRadians(a.toDouble() - 90.0)
            val isTop = a == 0
            val w = max(1.5f, safeR * (if (isTop) 0.05f else 0.03f))
            val color = if (isTop) theme.text else theme.quiet
            val rIn = if (isTop) ri * 0.78f else ri + (safeR - ri) * 0.25f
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

        // Arco exterior (PP): contenido entre ri y safeR
        pp?.let {
            val bandOuter = safeR - trackW * 0.5f
            val bandInner = ri + innerTrackW * 0.5f
            val maxBand = max(2f, bandOuter - bandInner)
            val w = max(2.5f, min(safeR * 0.14f, maxBand * 0.70f))
            val arcR = max(2f, bandOuter - w * 0.5f)
            val oval = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            c.drawArc(
                oval,
                (it.start - 90.0).toFloat(),
                max(2.0, it.arc).toFloat(),
                false,
                makeStrokePaint(theme.phase, w),
            )
        }

        // Arco interior (PPP): contenido dentro del anillo interior ri
        ppp?.let {
            val innerMax = ri - innerTrackW * 0.5f
            val w = max(2.5f, min(safeR * 0.14f, innerMax * 0.30f))
            val arcRi = max(2f, innerMax - w * 0.5f)
            val oval = RectF(cx - arcRi, cy - arcRi, cx + arcRi, cy + arcRi)
            c.drawArc(
                oval,
                (it.start - 90.0).toFloat(),
                max(2.0, it.arc).toFloat(),
                false,
                makeStrokePaint(theme.peak, w),
            )
        }

        // Etiqueta del lado (I / D) con tamaño estable
        val stableLabelSize = max(11f, min(ri * 0.62f, textPx * 0.78f))
        val lp = makeTextPaint(theme.text, stableLabelSize, bold = true, condensed = true)
        c.drawText(label, cx, cy + lp.textSize * 0.35f, lp)

        if (showAngles) {
            val angles = anglesText(pp)
            val peak = "pico " + anglesText(ppp)

            val apSize = max(11f, min(textPx * 0.72f, safeR * 0.44f))
            val pkSize = max(10f, min(textPx * 0.60f, safeR * 0.36f))

            val y1 = cy + safeR + trackW * 0.5f + apSize * 1.10f
            c.drawText(angles, cx, y1, makeTextPaint(theme.text, apSize, bold = true, condensed = true))
            c.drawText(peak, cx, y1 + pkSize * 1.18f, makeTextPaint(theme.peak, pkSize, bold = true, condensed = true))
        }
    }

    /**
     * Plataforma del pedal vista desde arriba con el punto de apoyo (PCO) y el valor (+/− mm)
     * colocado justamente debajo del pedal.
     */
    fun drawPedal(
        c: Canvas, rect: RectF, pcoMm: Double?, isLeft: Boolean, theme: Theme, textPx: Float,
        hist: IntArray? = null, label: String = if (isLeft) "IZQ" else "DER",
    ) {
        val valueBaseSize = max(11f, textPx * 0.78f)
        val labelSize = max(9f, textPx * 0.52f)
        val gapBelowPedal = max(3f, valueBaseSize * 0.22f)
        val valueLineH = valueBaseSize * 1.18f
        val topLabelY = rect.top + labelSize * 1.05f

        val bodyBottom = rect.bottom - gapBelowPedal - valueLineH
        val bodyTop = topLabelY + labelSize * 0.35f
        val body = RectF(
            rect.left + rect.width() * 0.08f,
            bodyTop,
            rect.right - rect.width() * 0.08f,
            max(bodyTop + 10f, bodyBottom),
        )
        if (body.height() < 8f || body.width() < 24f) return

        val radius = min(body.height(), body.width()) * 0.24f
        c.drawRoundRect(body, radius, radius, makeFillPaint(theme.surface))
        c.drawRoundRect(
            body,
            radius,
            radius,
            makeStrokePaint(theme.grid, max(1.5f, body.height() * 0.05f)),
        )

        c.drawLine(
            body.centerX(),
            body.top + 2f,
            body.centerX(),
            body.bottom - 2f,
            makeStrokePaint(theme.quiet, max(1.2f, body.height() * 0.03f), dashed = true),
        )

        val outsideLeft = isLeft
        val leftTag = if (outsideLeft) "EXT" else "INT"
        val rightTag = if (outsideLeft) "INT" else "EXT"

        c.drawText(
            leftTag,
            body.left + 2f,
            topLabelY,
            makeTextPaint(theme.quiet, labelSize, bold = true, condensed = true, align = Paint.Align.LEFT),
        )
        c.drawText(
            rightTag,
            body.right - 2f,
            topLabelY,
            makeTextPaint(theme.quiet, labelSize, bold = true, condensed = true, align = Paint.Align.RIGHT),
        )
        c.drawText(
            label,
            body.centerX(),
            topLabelY,
            makeTextPaint(theme.quiet, labelSize, bold = true, condensed = true, align = Paint.Align.CENTER),
        )

        val half = body.width() * 0.46f
        val scale = half / PCO_RANGE_MM
        fun xFor(mm: Double): Float {
            val outward = if (outsideLeft) -1f else 1f
            val clamped = mm.coerceIn(-PCO_RANGE_MM.toDouble(), PCO_RANGE_MM.toDouble())
            return body.centerX() + outward * (clamped * scale).toFloat()
        }

        if (hist != null) {
            val maxBin = hist.maxOrNull()?.takeIf { it > 0 }
            if (maxBin != null) {
                val barPaint = makeFillPaint(theme.phase, alpha = 105)
                val bw = max(1.5f, scale * 0.85f)
                for (i in hist.indices) {
                    val count = hist[i]
                    if (count == 0) continue
                    val mm = (i - 20).toDouble()
                    val x = xFor(mm)
                    val h = body.height() * 0.78f * count / maxBin
                    c.drawRect(
                        x - bw / 2f,
                        body.centerY() - h / 2f,
                        x + bw / 2f,
                        body.centerY() + h / 2f,
                        barPaint,
                    )
                }
            }
        }

        if (pcoMm != null) {
            val x = xFor(pcoMm)
            val rDot = max(4.5f, min(body.height() * 0.24f, 10f))
            c.drawCircle(x, body.centerY(), rDot, makeFillPaint(theme.peak))
            c.drawCircle(
                x,
                body.centerY(),
                rDot,
                makeStrokePaint(theme.background, max(1.5f, rDot * 0.28f)),
            )
        }

        val mmStr = mmText(pcoMm)
        val valueColor = when {
            pcoMm == null -> theme.quiet
            pcoMm > 0.0 -> theme.peak
            pcoMm < 0.0 -> theme.phase
            else -> theme.text
        }
        val valueY = body.bottom + gapBelowPedal + valueBaseSize * 0.92f
        c.drawText(
            mmStr,
            body.centerX(),
            valueY,
            makeTextPaint(valueColor, valueBaseSize, bold = true, condensed = true, align = Paint.Align.CENTER),
        )
    }

    fun drawPosition(c: Canvas, rect: RectF, position: RiderPosition?, ride: SegmentSummary?, theme: Theme, textPx: Float) {
        val standing = position?.isStanding == true
        val bigColor = when {
            position == null -> theme.quiet
            standing -> theme.standing
            else -> theme.seated
        }
        val word = when (position) {
            null -> "—"
            RiderPosition.SEATED, RiderPosition.TRANSITION_TO_SEATED -> "SENTADO"
            RiderPosition.STANDING, RiderPosition.TRANSITION_TO_STANDING -> "DE PIE"
        }
        val bigSize = max(14f, textPx * 1.15f)
        val lines = mutableListOf<String>()
        if (ride != null && ride.seatedS + ride.standingS > 0) {
            lines += "De pie ${duration(ride.standingS)} · ${ride.standCount} veces"
            ride.standingPct?.let { lines += String.format(Locale.US, "%.0f %% del tiempo", it) }
        }
        val smallSize = max(10f, textPx * 0.60f)
        val total = bigSize + lines.size * smallSize * 1.25f
        var y = rect.centerY() - total / 2f + bigSize * 0.85f

        c.drawText(word, rect.centerX(), y, makeTextPaint(bigColor, bigSize, bold = true, condensed = true, align = Paint.Align.CENTER))

        for (l in lines) {
            y += smallSize * 1.25f
            c.drawText(l, rect.centerX(), y, makeTextPaint(theme.text, smallSize, bold = false, condensed = false, align = Paint.Align.CENTER))
        }
    }

    /** Vista compacta de posición (sentado / de pie) con barra gráfica y datos para el bloque inferior. */
    fun drawPositionCompact(c: Canvas, rect: RectF, position: RiderPosition?, ride: SegmentSummary?, theme: Theme, textPx: Float) {
        if (rect.width() < 30f || rect.height() < 16f) return
        val standing = position?.isStanding == true
        val badgeText = when (position) {
            null -> "POSICIÓN —"
            RiderPosition.SEATED, RiderPosition.TRANSITION_TO_SEATED -> "SENTADO"
            RiderPosition.STANDING, RiderPosition.TRANSITION_TO_STANDING -> "DE PIE"
        }
        val badgeColor = when {
            position == null -> theme.quiet
            standing -> theme.standing
            else -> theme.seated
        }

        val headSize = max(10f, min(textPx * 0.68f, rect.height() * 0.34f))
        val detailSize = max(9f, min(textPx * 0.56f, rect.height() * 0.28f))
        val barH = max(7f, min(rect.height() * 0.24f, 16f))
        val padX = rect.width() * 0.05f
        val leftX = rect.left + padX
        val rightX = rect.right - padX
        val barW = max(10f, rightX - leftX)

        val topY = rect.top + headSize * 0.95f
        c.drawText(badgeText, leftX, topY, makeTextPaint(badgeColor, headSize, bold = true, condensed = true, align = Paint.Align.LEFT))

        val pctText = ride?.standingPct?.let {
            val standPct = it.roundToInt().coerceIn(0, 100)
            val seatPct = 100 - standPct
            "Sent. ${seatPct}% · Pie ${standPct}%"
        } ?: ""
        if (pctText.isNotEmpty()) {
            c.drawText(pctText, rightX, topY, makeTextPaint(theme.text, detailSize, bold = true, condensed = true, align = Paint.Align.RIGHT))
        }

        val barTop = topY + max(3f, detailSize * 0.32f)
        val barRect = RectF(leftX, barTop, rightX, min(rect.bottom - detailSize * 1.25f, barTop + barH))
        val rad = barRect.height() * 0.35f
        c.drawRoundRect(barRect, rad, rad, makeFillPaint(theme.grid))

        val seatedS = ride?.seatedS ?: 0
        val standingS = ride?.standingS ?: 0
        val totalS = seatedS + standingS
        if (totalS > 0 && barRect.height() >= 4f) {
            val seatW = barW * seatedS.toFloat() / totalS
            c.save()
            c.clipRect(barRect)
            if (seatW > 0f) {
                c.drawRect(leftX, barRect.top, leftX + seatW, barRect.bottom, makeFillPaint(theme.seated))
            }
            if (standingS > 0) {
                c.drawRect(leftX + seatW, barRect.top, rightX, barRect.bottom, makeFillPaint(theme.standing))
            }
            c.restore()
            c.drawRoundRect(barRect, rad, rad, makeStrokePaint(theme.grid, 1.2f))
        }

        val summaryLine = if (ride != null && totalS > 0) {
            "De pie ${duration(standingS)} · ${ride.standCount} veces"
        } else {
            "Sin acumulado de posición aún"
        }
        val bottomY = min(rect.bottom - 2f, barRect.bottom + detailSize * 1.15f)
        c.drawText(summaryLine, rect.centerX(), bottomY, makeTextPaint(theme.quiet, detailSize, bold = false, condensed = true, align = Paint.Align.CENTER))
    }

    fun drawMessage(c: Canvas, rect: RectF, message: String, theme: Theme, textPx: Float, color: Int = theme.quiet) {
        val baseSize = max(10f, textPx * 0.70f)
        val measureP = makeTextPaint(color, baseSize, bold = true, condensed = false, align = Paint.Align.CENTER)
        val words = message.split(" ")
        val lines = mutableListOf<String>()
        var cur = ""
        for (w in words) {
            val t = if (cur.isEmpty()) w else "$cur $w"
            if (measureP.measureText(t) > rect.width() * 0.92f && cur.isNotEmpty()) {
                lines += cur
                cur = w
            } else cur = t
        }
        if (cur.isNotEmpty()) lines += cur
        val lh = baseSize * 1.2f
        var y = rect.centerY() - (lines.size - 1) * lh / 2f + baseSize * 0.35f
        for (l in lines) {
            c.drawText(l, rect.centerX(), y, makeTextPaint(color, baseSize, bold = true, condensed = false, align = Paint.Align.CENTER))
            y += lh
        }
    }

    private fun title(c: Canvas, text: String, shortText: String, w: Float, theme: Theme, textPx: Float): Float {
        val baseSize = max(9f, min(textPx * 0.50f, w * 0.085f))
        val maxW = w * 0.94f
        val fullPaint = makeTextPaint(theme.quiet, baseSize, bold = true, condensed = true, align = Paint.Align.LEFT)
        val chosen = if (fullPaint.measureText(text) <= maxW) text else shortText
        val p = makeTextPaint(theme.quiet, baseSize, bold = true, condensed = true, align = Paint.Align.LEFT)
        while (p.measureText(chosen) > maxW && p.textSize > 8f) {
            p.textSize *= 0.9f
        }
        c.drawText(chosen, w * 0.03f, p.textSize * 1.15f, p)
        return p.textSize * 1.45f
    }

    fun renderField(
        kind: FieldKind,
        state: LiveState,
        widthPx: Int,
        heightPx: Int,
        textPx: Float,
        night: Boolean,
        bottomMode: BottomMetricMode = BottomMetricMode.PCO,
    ): Bitmap {
        val w0 = max(40, widthPx)
        val h0 = max(30, heightPx)
        val s = min(1.0, sqrt(MAX_PIXELS.toDouble() / (w0.toDouble() * h0))).toFloat()
        val bmp = Bitmap.createBitmap(max(1, (w0 * s).toInt()), max(1, (h0 * s).toInt()), Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        val theme = Theme(night)
        c.drawColor(theme.background)
        c.scale(s, s)
        drawFieldContent(c, kind, state, w0.toFloat(), h0.toFloat(), textPx, theme, bottomMode)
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
        bottomMode: BottomMetricMode = BottomMetricMode.PCO,
    ) {
        val (titleText, shortTitle) = when (kind) {
            FieldKind.FULL -> if (bottomMode == BottomMetricMode.PCO) "DINÁMICAS · PCO" to "DINÁMICAS · PCO" else "DINÁMICAS · POSICIÓN" to "DINÁMICAS · POS."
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
        val data: Snapshot = state.avg3 ?: state.now
        when (kind) {
            FieldKind.PHASE -> drawCrankPair(c, area, data, theme, textPx)
            FieldKind.PCO -> drawPedalPair(c, area, data.pcoLeftMm?.toDouble(), data.pcoRightMm?.toDouble(), theme, textPx)
            FieldKind.POSITION -> drawPosition(c, area, state.now.position, state.ride, theme, textPx)
            FieldKind.FULL -> drawFull(c, area, state, data, theme, textPx, bottomMode)
        }
    }

    fun drawCrankPair(c: Canvas, area: RectF, data: Snapshot, theme: Theme, textPx: Float, showAngles: Boolean = true) {
        val textBlock = if (showAngles) textPx * 0.72f * 1.15f + textPx * 0.60f * 1.18f + 4f else 0f
        val halfW = area.width() / 2f
        val availH = max(12f, area.height() - textBlock)
        val r = max(10f, min(halfW * 0.34f, availH * 0.38f))
        val cy = max(area.top + r + 3f, area.top + availH * 0.48f)

        drawSingleCrankSlot(c, area.left, area.top, halfW, area.height(), area.left + halfW * 0.5f, cy, r, data.ppLeft, data.pppLeft, "I", theme, textPx, showAngles)
        drawSingleCrankSlot(c, area.left + halfW, area.top, halfW, area.height(), area.left + halfW * 1.5f, cy, r, data.ppRight, data.pppRight, "D", theme, textPx, showAngles)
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
    ) {
        c.save()
        c.clipRect(slotLeft, slotTop, slotLeft + slotW, slotTop + slotH)
        drawCrank(c, cx, cy, r, pp, ppp, label, theme, textPx, showAngles, slotW * 0.94f)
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
    ) {
        val halfW = area.width() / 2f
        val pad = halfW * 0.06f
        drawPedal(c, RectF(area.left + pad, area.top, area.left + halfW - pad, area.bottom), left, true, theme, textPx, histL)
        drawPedal(c, RectF(area.left + halfW + pad, area.top, area.right - pad, area.bottom), right, false, theme, textPx, histR)
    }

    private fun drawFull(
        c: Canvas,
        area: RectF,
        state: LiveState,
        data: Snapshot,
        theme: Theme,
        textPx: Float,
        bottomMode: BottomMetricMode,
    ) {
        val h = area.height()
        if (h < textPx * 4.5f) {
            drawCrankPair(c, area, data, theme, textPx, showAngles = false)
            return
        }
        val crankH = h * 0.58f
        val bottomH = h * 0.36f
        val crankArea = RectF(area.left, area.top, area.right, area.top + crankH)
        val bottomArea = RectF(area.left, crankArea.bottom + h * 0.02f, area.right, crankArea.bottom + h * 0.02f + bottomH)

        drawCrankPair(c, crankArea, data, theme, textPx)
        when (bottomMode) {
            BottomMetricMode.PCO -> drawPedalPair(c, bottomArea, data.pcoLeftMm?.toDouble(), data.pcoRightMm?.toDouble(), theme, textPx * 0.85f)
            BottomMetricMode.POSITION -> drawPositionCompact(c, bottomArea, state.now.position, state.ride, theme, textPx * 0.85f)
        }
    }

    /** Rango de PCO representado a cada lado del centro, en mm. */
    const val PCO_RANGE_MM = 15f
}