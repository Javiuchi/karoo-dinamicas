package es.dinamicas.karoo.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import es.dinamicas.karoo.ant.AntLinkStatus
import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.DynamicsHub
import es.dinamicas.karoo.data.LiveState
import es.dinamicas.karoo.data.Snapshot
import es.dinamicas.karoo.extension.FullBottomModeStore
import es.dinamicas.karoo.render.DynamicsPainter
import es.dinamicas.karoo.render.FieldKind
import es.dinamicas.karoo.render.Theme
import kotlin.math.max
import kotlin.math.min

fun Context.dp(v: Float): Float = v * resources.displayMetrics.density
fun Context.dpi(v: Int): Int = (v * resources.displayMetrics.density).toInt()
fun Context.isNight(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
fun Context.uiTheme(): Theme = Theme(isNight())
fun Context.bodyTextPx(): Float = 18f * resources.displayMetrics.scaledDensity

fun Context.vertical(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dpi(12), dpi(8), dpi(12), dpi(12))
}

fun Context.titleText(text: String): TextView = TextView(this).apply {
    this.text = text
    textSize = 24f
    setTypeface(typeface, Typeface.BOLD)
    setTextColor(uiTheme().text)
    setPadding(0, dpi(6), 0, dpi(6))
}

fun Context.sectionText(text: String): TextView = TextView(this).apply {
    this.text = text
    textSize = 18f
    setTypeface(typeface, Typeface.BOLD)
    setTextColor(uiTheme().text)
    setPadding(0, dpi(16), 0, dpi(4))
}

fun Context.bodyText(text: String, quiet: Boolean = false): TextView = TextView(this).apply {
    this.text = text
    textSize = 15f
    val t = uiTheme()
    setTextColor(if (quiet) t.quiet else t.text)
    setPadding(0, dpi(2), 0, dpi(2))
}

fun Context.actionButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
    this.text = text
    isAllCaps = false
    textSize = 16f
    setOnClickListener { onClick() }
}

fun LinearLayout.addFull(v: View, heightPx: Int = ViewGroup.LayoutParams.WRAP_CONTENT) {
    addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightPx))
}

/** Arcos de fase de potencia (izquierda y derecha). */
class CranksView(context: Context) : View(context) {
    var data: Snapshot? = null
        set(v) { field = v; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val d = data ?: return
        DynamicsPainter.drawCrankPair(canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()), d, context.uiTheme(), context.bodyTextPx())
    }
}

/** Pedales con el PCO medio y su distribución. */
class PedalsView(context: Context) : View(context) {
    var left: Double? = null
    var right: Double? = null
    var histLeft: IntArray? = null
    var histRight: IntArray? = null

    override fun onDraw(canvas: Canvas) {
        DynamicsPainter.drawPedalPair(
            canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()), left, right,
            context.uiTheme(), context.bodyTextPx(), histLeft, histRight,
        )
    }
}

/** El campo completo en vivo, para probar los pedales sin empezar una actividad. */
class LiveFieldView(context: Context) : View(context) {
    var state: LiveState = LiveState()
        set(v) { field = v; invalidate() }

    private val diagPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val t = context.uiTheme()
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(t.background)

        val headerH = context.dp(36f)
        if (h > headerH + context.dp(40f)) {
            bgPaint.color = t.surface
            canvas.drawRect(0f, 0f, w, headerH, bgPaint)
            bgPaint.color = t.grid
            canvas.drawLine(0f, headerH, w, headerH, bgPaint)

            val stLabel = when (state.status) {
                AntLinkStatus.STARTING -> "ANT: iniciando"
                AntLinkStatus.SEARCHING -> "ANT: buscando medidor"
                AntLinkStatus.TRACKING -> "ANT: enganchado"
                AntLinkStatus.NO_CHANNEL -> "ANT: sin canales libres"
                AntLinkStatus.NO_ANT_SERVICE -> "ANT: sin servicio ANT+"
                AntLinkStatus.STOPPED -> "ANT: parado"
            }
            val n = state.now
            val info1 = "$stLabel · ${n.powerW ?: "—"} W · ${n.cadenceRpm ?: "—"} rpm · din:${if (n.hasDynamics) "SI" else "NO"}"
            val info2 = DynamicsHub.pageCountsSummary()
            diagPaint.textSize = context.dp(11f)
            diagPaint.color = t.quiet
            canvas.drawText(info1, context.dp(8f), context.dp(14f), diagPaint)
            canvas.drawText(info2, context.dp(8f), context.dp(28f), diagPaint)

            val mode = FullBottomModeStore.mode.value
            canvas.save()
            canvas.translate(0f, headerH)
            DynamicsPainter.drawFieldContent(canvas, FieldKind.FULL, state, w, h - headerH, context.bodyTextPx(), t, mode)
            canvas.restore()
        } else {
            val mode = FullBottomModeStore.mode.value
            DynamicsPainter.drawFieldContent(canvas, FieldKind.FULL, state, w, h, context.bodyTextPx(), t, mode)
        }
    }
}

/** Barra de reparto sentado / de pie. */
class SplitBarView(context: Context) : View(context) {
    var seatedS = 0
    var standingS = 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val t = context.uiTheme()
        val total = seatedS + standingS
        val r = RectF(0f, 0f, width.toFloat(), height.toFloat())
        p.color = t.grid
        canvas.drawRoundRect(r, height / 4f, height / 4f, p)
        if (total == 0) return
        val split = width * seatedS.toFloat() / total
        p.color = t.seated
        canvas.drawRect(0f, 0f, split, height.toFloat(), p)
        p.color = t.standing
        canvas.drawRect(split, 0f, width.toFloat(), height.toFloat(), p)
    }
}

/**
 * Gráfica temporal sencilla: varias series con huecos (NaN), eje Y automático o fijo y, opcionalmente,
 * una franja inferior con la posición (sentado / de pie).
 */
class TimeSeriesView(context: Context) : View(context) {
    data class Series(val name: String, val values: FloatArray, val color: Int)

    var title: String = ""
    var unit: String = ""
    var series: List<Series> = emptyList()
    var yMin: Float? = null
    var yMax: Float? = null
    var positions: Array<RiderPosition?>? = null
    var durationS: Int = 0

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint()

    override fun onDraw(canvas: Canvas) {
        val t = context.uiTheme()
        val px = context.bodyTextPx()
        text.textSize = px * 0.7f
        text.color = t.text
        text.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(title, 0f, text.textSize, text)

        // Leyenda acotada al ancho disponible
        var lx = text.measureText(title) + px * 0.8f
        text.typeface = Typeface.DEFAULT
        for (s in series) {
            val wName = text.measureText(s.name)
            if (lx + wName <= width) {
                text.color = s.color
                canvas.drawText(s.name, lx, text.textSize, text)
            }
            lx += wName + px * 0.6f
        }

        val top = text.textSize * 1.6f
        val stripH = if (positions != null) context.dp(8f) else 0f
        val bottom = height - text.textSize * 1.4f - stripH
        val right = width.toFloat() - 4f
        if (bottom <= top) return

        val all = series.flatMap { s -> s.values.filter { !it.isNaN() } }
        if (all.isEmpty() && positions == null) {
            text.color = t.quiet
            canvas.drawText("Sin datos", 0f, (top + bottom) / 2f, text)
            return
        }

        var lo = yMin ?: (all.minOrNull() ?: 0f)
        var hi = yMax ?: (all.maxOrNull() ?: 1f)
        if (hi - lo < 1e-3f) { lo -= 1f; hi += 1f }
        val pad = (hi - lo) * 0.08f
        if (yMin == null) lo -= pad
        if (yMax == null) hi += pad

        val sampleLabel = "${lo.toInt()}$unit"
        val sampleLabelHi = "${hi.toInt()}$unit"
        val maxLabelW = max(text.measureText(sampleLabel), text.measureText(sampleLabelHi))
        val left = max(px * 2.2f, maxLabelW + context.dp(6f))
        if (right <= left + 10f) return

        fun y(v: Float) = bottom - (v - lo) / (hi - lo) * (bottom - top)

        // Rejilla y etiquetas del eje Y
        fill.color = t.grid
        text.color = t.quiet
        text.textAlign = Paint.Align.RIGHT
        for (k in 0..2) {
            val v = lo + (hi - lo) * k / 2f
            val yy = y(v)
            canvas.drawLine(left, yy, right, yy, fill)
            canvas.drawText("${v.toInt()}$unit", left - context.dp(4f), yy + text.textSize * 0.35f, text)
        }
        text.textAlign = Paint.Align.LEFT

        for (s in series) {
            val n = s.values.size
            if (n < 2) continue
            line.color = s.color
            val path = Path()
            var started = false
            for (i in 0 until n) {
                val v = s.values[i]
                if (v.isNaN()) { started = false; continue }
                val x = left + (right - left) * i / (n - 1)
                if (!started) { path.moveTo(x, y(v)); started = true } else path.lineTo(x, y(v))
            }
            canvas.drawPath(path, line)
        }

        positions?.let { pos ->
            val n = pos.size
            if (n > 0) {
                val sy = bottom + 2f
                for (i in 0 until n) {
                    val p = pos[i] ?: continue
                    fill.color = if (p.isStanding) t.standing else t.seated
                    val x0 = left + (right - left) * i / n
                    val x1 = left + (right - left) * (i + 1) / n
                    canvas.drawRect(x0, sy, max(x1, x0 + 1f), sy + stripH, fill)
                }
            }
        }

        // Eje X: duración
        text.color = t.quiet
        canvas.drawText("0:00", left, height - 4f, text)
        text.textAlign = Paint.Align.RIGHT
        canvas.drawText(DynamicsPainter.duration(durationS), right, height - 4f, text)
        text.textAlign = Paint.Align.LEFT
        fill.color = Color.TRANSPARENT
    }

    companion object {
        /** Reduce una serie a [buckets] puntos (media por tramo, ignorando huecos). */
        fun downsample(values: List<Float>, buckets: Int): FloatArray {
            if (values.isEmpty()) return FloatArray(0)
            val n = min(buckets, values.size)
            return FloatArray(n) { b ->
                val from = values.size * b / n
                val to = max(from + 1, values.size * (b + 1) / n)
                var sum = 0f
                var cnt = 0
                for (i in from until to) {
                    val v = values[i]
                    if (!v.isNaN()) { sum += v; cnt++ }
                }
                if (cnt == 0) Float.NaN else sum / cnt
            }
        }
    }
}

fun Context.centered(text: String): TextView = bodyText(text, quiet = true).apply { gravity = Gravity.CENTER }