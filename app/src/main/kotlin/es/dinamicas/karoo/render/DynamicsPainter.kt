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

/** Colores para día y noche. */
class Theme(val night: Boolean) {
    val background = if (night) Color.BLACK else Color.WHITE
    val text = if (night) Color.rgb(238, 238, 238) else Color.rgb(17, 17, 17)
    val quiet = if (night) Color.rgb(160, 160, 160) else Color.rgb(100, 100, 100)
    val grid = if (night) Color.rgb(80, 80, 80) else Color.rgb(200, 200, 200)
    val phase = if (night) Color.rgb(60, 208, 227) else Color.rgb(11, 143, 163)
    val peak = if (night) Color.rgb(255, 176, 77) else Color.rgb(230, 120, 20)
    val standing = peak
    val seated = phase
    val warning = if (night) Color.rgb(255, 120, 120) else Color.rgb(190, 30, 30)
}

enum class FieldKind { FULL, PHASE, PCO, POSITION }

/** Dibujo de los gráficos de Dinámicas, compartido por los campos en vivo y la pantalla de análisis. */
object DynamicsPainter {

    /** Límite de píxeles del mapa de bits que viaja al Karoo en cada actualización (RGB_565 = 2 bytes/px). */
    private const val MAX_PIXELS = 160_000

    private fun paint(color: Int, sizePx: Float = 0f, bold: Boolean = false, align: Paint.Align = Paint.Align.CENTER) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = sizePx
            textAlign = align
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
    }

    fun deg(v: Double?): String = v?.let { "${it.roundToInt()}°" } ?: "—"

    fun anglesText(a: Angles?): String = a?.let { "${it.start.roundToInt()}°–${it.end.roundToInt()}°" } ?: "—"

    fun mmText(v: Double?): String = v?.let { String.format(Locale.US, "%+d mm", it.roundToInt()).replace('-', '−') } ?: "— mm"

    fun duration(s: Int): String {
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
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
     * arco interior más grueso = fase de potencia máxima.
     */
    fun drawCrank(
        c: Canvas, cx: Float, cy: Float, r: Float,
        pp: Angles?, ppp: Angles?, label: String, theme: Theme, textPx: Float, showAngles: Boolean = true,
        maxTextWidth: Float = r * 2.8f,
    ) {
        val ring = stroke(theme.grid, max(1.5f, r * 0.05f))
        c.drawCircle(cx, cy, r, ring)
        // Marcas a 0, 90, 180 y 270°
        val tick = stroke(theme.quiet, max(1.5f, r * 0.04f))
        for (a in 0 until 360 step 90) {
            val rad = Math.toRadians(a.toDouble() - 90.0)
            val x1 = cx + (r * 0.88f) * cos(rad).toFloat()
            val y1 = cy + (r * 0.88f) * sin(rad).toFloat()
            val x2 = cx + (r * 1.12f) * cos(rad).toFloat()
            val y2 = cy + (r * 1.12f) * sin(rad).toFloat()
            c.drawLine(x1, y1, x2, y2, tick)
        }
        pp?.let {
            val w = max(4f, r * 0.20f)
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(oval, (it.start - 90.0).toFloat(), max(2.0, it.arc).toFloat(), false, stroke(theme.phase, w))
        }
        ppp?.let {
            val ri = r * 0.68f
            val w = max(5f, r * 0.26f)
            val oval = RectF(cx - ri, cy - ri, cx + ri, cy + ri)
            c.drawArc(oval, (it.start - 90.0).toFloat(), max(2.0, it.arc).toFloat(), false, stroke(theme.peak, w))
        }
        // Etiqueta del lado en el centro
        val lp = paint(theme.text, textPx * 0.9f, bold = true)
        c.drawText(label, cx, cy + lp.textSize * 0.35f, lp)
        if (showAngles) {
            val ap = paint(theme.text, textPx * 0.8f, bold = true)
            val angles = anglesText(pp)
            fitText(ap, angles, maxTextWidth)
            val pk = paint(theme.peak, textPx * 0.65f)
            val peak = "pico " + anglesText(ppp)
            fitText(pk, peak, maxTextWidth)
            val y1 = cy + r * 1.12f + textPx * 0.8f * 1.15f
            c.drawText(angles, cx, y1, ap)
            c.drawText(peak, cx, y1 + textPx * 0.65f * 1.25f, pk)
        }
    }

    /**
     * Pedal visto desde arriba con el punto de apoyo. El eje horizontal es el del pedal (a lo largo del eje).
     * Convención: PCO positivo = hacia el exterior del pedal (izquierda en el pie izquierdo, derecha en el
     * derecho). Pendiente de confirmar contra un Edge con los mismos pedales.
     */
    fun drawPedal(
        c: Canvas, rect: RectF, pcoMm: Double?, isLeft: Boolean, theme: Theme, textPx: Float,
        hist: IntArray? = null, label: String = if (isLeft) "IZQ" else "DER",
    ) {
        val valueP = paint(theme.text, textPx * 0.8f, bold = true)
        val labelP = paint(theme.quiet, textPx * 0.55f)
        val textH = valueP.textSize * 1.3f
        val body = RectF(rect.left + rect.width() * 0.12f, rect.top + labelP.textSize * 1.4f, rect.right - rect.width() * 0.12f, rect.bottom - textH)
        if (body.height() < 6f || body.width() < 20f) return
        val half = body.width() / 2f
        val radius = min(body.height(), body.width()) * 0.22f
        c.drawRoundRect(body, radius, radius, stroke(theme.grid, max(1.5f, body.height() * 0.05f)))
        // Línea central (centro de la plataforma)
        val center = Paint(stroke(theme.quiet, max(1f, body.height() * 0.025f))).apply {
            pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
        }
        c.drawLine(body.centerX(), body.top + 2f, body.centerX(), body.bottom - 2f, center)
        // Exterior / interior
        val outsideLeft = isLeft
        c.drawText(if (outsideLeft) "ext" else "int", body.left + 2f, rect.top + labelP.textSize, Paint(labelP).apply { textAlign = Paint.Align.LEFT })
        c.drawText(if (outsideLeft) "int" else "ext", body.right - 2f, rect.top + labelP.textSize, Paint(labelP).apply { textAlign = Paint.Align.RIGHT })
        c.drawText(label, body.centerX(), rect.top + labelP.textSize, labelP)

        val scale = half / PCO_RANGE_MM
        fun xFor(mm: Double): Float {
            val outward = if (outsideLeft) -1f else 1f
            return (body.centerX() + outward * (mm.coerceIn(-PCO_RANGE_MM.toDouble(), PCO_RANGE_MM.toDouble()) * scale).toFloat())
        }
        // Distribución (en el análisis)
        if (hist != null) {
            val maxBin = hist.maxOrNull()?.takeIf { it > 0 }
            if (maxBin != null) {
                val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.phase; alpha = 90 }
                val bw = max(1f, scale * 0.9f)
                for (i in hist.indices) {
                    if (hist[i] == 0) continue
                    val mm = (i - 20).toDouble()
                    val x = xFor(mm)
                    val h = body.height() * 0.8f * hist[i] / maxBin
                    c.drawRect(x - bw / 2, body.centerY() - h / 2, x + bw / 2, body.centerY() + h / 2, bar)
                }
            }
        }
        if (pcoMm != null) {
            val x = xFor(pcoMm)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.peak }
            c.drawCircle(x, body.centerY(), max(4f, body.height() * 0.22f), dot)
        }
        c.drawText(mmText(pcoMm), body.centerX(), rect.bottom - valueP.textSize * 0.25f, valueP)
    }

    fun drawPosition(c: Canvas, rect: RectF, position: RiderPosition?, ride: SegmentSummary?, theme: Theme, textPx: Float) {
        val standing = position?.isStanding == true
        val big = paint(if (position == null) theme.quiet else if (standing) theme.standing else theme.seated, textPx * 1.25f, bold = true)
        val word = when (position) {
            null -> "—"
            RiderPosition.SEATED, RiderPosition.TRANSITION_TO_SEATED -> "SENTADO"
            RiderPosition.STANDING, RiderPosition.TRANSITION_TO_STANDING -> "DE PIE"
        }
        fitText(big, word, rect.width() * 0.95f)
        val small = paint(theme.text, textPx * 0.62f)
        val lines = mutableListOf<String>()
        if (ride != null && ride.seatedS + ride.standingS > 0) {
            lines += "De pie ${duration(ride.standingS)} · ${ride.standCount} veces"
            ride.standingPct?.let { lines += String.format(Locale.US, "%.0f %% del tiempo", it) }
        }
        val total = big.textSize + lines.size * small.textSize * 1.25f
        var y = rect.centerY() - total / 2f + big.textSize * 0.85f
        c.drawText(word, rect.centerX(), y, big)
        for (l in lines) {
            y += small.textSize * 1.25f
            fitText(small, l, rect.width() * 0.95f)
            c.drawText(l, rect.centerX(), y, small)
        }
    }

    fun drawMessage(c: Canvas, rect: RectF, message: String, theme: Theme, textPx: Float, color: Int = theme.quiet) {
        val p = paint(color, textPx * 0.7f, bold = true)
        // Hasta dos líneas
        val words = message.split(" ")
        val lines = mutableListOf<String>()
        var cur = ""
        for (w in words) {
            val t = if (cur.isEmpty()) w else "$cur $w"
            if (p.measureText(t) > rect.width() * 0.92f && cur.isNotEmpty()) {
                lines += cur
                cur = w
            } else cur = t
        }
        if (cur.isNotEmpty()) lines += cur
        val lh = p.textSize * 1.2f
        var y = rect.centerY() - (lines.size - 1) * lh / 2f + p.textSize * 0.35f
        for (l in lines) {
            fitText(p, l, rect.width() * 0.95f)
            c.drawText(l, rect.centerX(), y, p)
            y += lh
        }
    }

    private fun fitText(p: Paint, text: String, maxWidth: Float) {
        var w = p.measureText(text)
        while (w > maxWidth && p.textSize > 8f) {
            p.textSize = p.textSize * 0.92f
            w = p.measureText(text)
        }
    }

    private fun title(c: Canvas, text: String, w: Float, theme: Theme, textPx: Float): Float {
        val p = paint(theme.quiet, textPx * 0.5f, bold = true, align = Paint.Align.LEFT)
        c.drawText(text, w * 0.03f, p.textSize * 1.1f, p)
        return p.textSize * 1.4f
    }

    // ---------------------------------------------------------------- campos completos

    /** Dibuja un campo gráfico completo en un mapa de bits del tamaño del hueco del Karoo. */
    fun renderField(kind: FieldKind, state: LiveState, widthPx: Int, heightPx: Int, textPx: Float, night: Boolean): Bitmap {
        val w0 = max(40, widthPx)
        val h0 = max(30, heightPx)
        val s = min(1.0, sqrt(MAX_PIXELS.toDouble() / (w0.toDouble() * h0))).toFloat()
        val bmp = Bitmap.createBitmap(max(1, (w0 * s).toInt()), max(1, (h0 * s).toInt()), Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        val theme = Theme(night)
        c.drawColor(theme.background)
        c.scale(s, s)
        drawFieldContent(c, kind, state, w0.toFloat(), h0.toFloat(), textPx, theme)
        return bmp
    }

    fun drawFieldContent(c: Canvas, kind: FieldKind, state: LiveState, w: Float, h: Float, textPx: Float, theme: Theme) {
        val titleText = when (kind) {
            FieldKind.FULL -> "DINÁMICAS"
            FieldKind.PHASE -> "FASE DE POTENCIA"
            FieldKind.PCO -> "PCO"
            FieldKind.POSITION -> "POSICIÓN"
        }
        val top = title(c, titleText, w, theme, textPx)
        val area = RectF(0f, top, w, h)
        val msg = statusMessage(state.status)
        if (msg != null) {
            drawMessage(c, area, msg, theme, textPx, if (state.status == AntLinkStatus.NO_CHANNEL) theme.warning else theme.quiet)
            return
        }
        val data: Snapshot = state.avg3 ?: state.now
        when (kind) {
            FieldKind.PHASE -> drawCrankPair(c, area, data, theme, textPx)
            FieldKind.PCO -> drawPedalPair(c, area, data.pcoLeftMm?.toDouble(), data.pcoRightMm?.toDouble(), theme, textPx)
            FieldKind.POSITION -> drawPosition(c, area, state.now.position, state.ride, theme, textPx)
            FieldKind.FULL -> drawFull(c, area, state, data, theme, textPx)
        }
    }

    fun drawCrankPair(c: Canvas, area: RectF, data: Snapshot, theme: Theme, textPx: Float, showAngles: Boolean = true) {
        val textBlock = if (showAngles) textPx * 0.8f * 1.15f + textPx * 0.65f * 1.25f + 4f else 0f
        val halfW = area.width() / 2f
        val r = max(8f, min(halfW * 0.36f, (area.height() - textBlock) * 0.40f))
        val cy = area.top + (area.height() - textBlock) / 2f
        drawCrank(c, area.left + halfW / 2f, cy, r, data.ppLeft, data.pppLeft, "I", theme, textPx, showAngles, halfW * 0.94f)
        drawCrank(c, area.left + halfW * 1.5f, cy, r, data.ppRight, data.pppRight, "D", theme, textPx, showAngles, halfW * 0.94f)
    }

    fun drawPedalPair(c: Canvas, area: RectF, left: Double?, right: Double?, theme: Theme, textPx: Float, histL: IntArray? = null, histR: IntArray? = null) {
        val halfW = area.width() / 2f
        val pad = halfW * 0.06f
        drawPedal(c, RectF(area.left + pad, area.top, area.left + halfW - pad, area.bottom), left, true, theme, textPx, histL)
        drawPedal(c, RectF(area.left + halfW + pad, area.top, area.right - pad, area.bottom), right, false, theme, textPx, histR)
    }

    private fun drawFull(c: Canvas, area: RectF, state: LiveState, data: Snapshot, theme: Theme, textPx: Float) {
        val h = area.height()
        if (h < textPx * 6f) {
            // Hueco bajo: solo los arcos, sin textos de ángulos.
            drawCrankPair(c, area, data, theme, textPx, showAngles = false)
            return
        }
        val crankArea = RectF(area.left, area.top, area.right, area.top + h * 0.56f)
        val pedalArea = RectF(area.left, crankArea.bottom, area.right, crankArea.bottom + h * 0.26f)
        val bottom = RectF(area.left, pedalArea.bottom, area.right, area.bottom)
        drawCrankPair(c, crankArea, data, theme, textPx)
        drawPedalPair(c, pedalArea, data.pcoLeftMm?.toDouble(), data.pcoRightMm?.toDouble(), theme, textPx * 0.85f)
        // Línea inferior: potencia, balance y posición
        val p = paint(theme.text, textPx * 0.75f, bold = true)
        val power = data.powerW?.let { "$it W" } ?: "— W"
        val bal = data.balanceRightPct?.let { "${100 - it}/$it" } ?: "—/—"
        val pos = when (state.now.position) {
            null -> "—"
            RiderPosition.STANDING, RiderPosition.TRANSITION_TO_STANDING -> "DE PIE"
            else -> "SENTADO"
        }
        val y = bottom.centerY() + p.textSize * 0.35f
        val third = bottom.width() / 3f
        c.drawText(power, bottom.left + third * 0.5f, y, p)
        c.drawText(bal, bottom.left + third * 1.5f, y, p)
        val posP = Paint(p).apply { color = if (state.now.position?.isStanding == true) theme.standing else theme.seated }
        fitText(posP, pos, third * 0.95f)
        c.drawText(pos, bottom.left + third * 2.5f, y, posP)
    }

    /** Rango de PCO representado a cada lado del centro, en mm. */
    const val PCO_RANGE_MM = 15f
}
