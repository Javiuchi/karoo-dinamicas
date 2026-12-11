package es.dinamicas.karoo.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import es.dinamicas.karoo.data.Prefs
import es.dinamicas.karoo.data.WarningThresholds

/** Personalización del campo de Fase de Potencia y umbrales de aviso en rojo por pierna. */
class FieldSettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var pcoLeftLabel: TextView
    private lateinit var pcoRightLabel: TextView
    private lateinit var ppLeftLabel: TextView
    private lateinit var ppRightLabel: TextView
    private lateinit var pppLeftLabel: TextView
    private lateinit var pppRightLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = vertical()
        root.addFull(titleText("Campos y avisos"))
        root.addFull(
            bodyText(
                "Configura qué elementos se ven en el campo de Fase de Potencia y qué umbrales avisan en rojo " +
                    "en cada pierna. El diseño se adapta automáticamente al espacio disponible.",
                quiet = true,
            ),
        )

        // 1. Gráficos visuales
        root.addFull(sectionText("Gráficos de bielas"))
        root.addFull(
            optionBlock(
                label = "Gráficos de bielas (I / D)",
                help = "Dibuja los círculos izquierdo y derecho con el arco exterior de fase (FP) y el arco interior de pico (P) en tiempo real.",
                initial = prefs.showCranks,
                onChanged = { prefs.showCranks = it },
            ),
        )

        // 2. Fase de potencia general (FP): primero datos instantáneos, luego medias
        root.addFull(sectionText("Fase de potencia general (FP)"))
        root.addFull(subSectionText("Datos instantáneos (en tiempo real)"))
        root.addFull(
            optionBlock(
                label = "FP instantánea",
                help = "Muestra los grados totales de arco propulsor (FP) de cada pedalada en el instante actual (piernas I y D).",
                initial = prefs.showNowPp,
                onChanged = { prefs.showNowPp = it },
            ),
        )
        root.addFull(
            optionBlock(
                label = "Rango angular de FP instantánea",
                help = "Muestra entre paréntesis el ángulo de inicio y fin (ej. 359°–199°) del arco de FP instantáneo.",
                initial = prefs.showNowPpRange,
                onChanged = { prefs.showNowPpRange = it },
            ),
        )

        root.addFull(subSectionText("Datos medios de la sesión"))
        root.addFull(
            optionBlock(
                label = "Media FP",
                help = "Muestra el valor medio acumulado de los grados de arco de FP a lo largo de la salida.",
                initial = prefs.showAvgPp,
                onChanged = { prefs.showAvgPp = it },
            ),
        )
        root.addFull(
            optionBlock(
                label = "Rango angular de media FP",
                help = "Muestra entre paréntesis el ángulo medio de inicio y fin acumulado durante la sesión para FP.",
                initial = prefs.showAvgPpRange,
                onChanged = { prefs.showAvgPpRange = it },
            ),
        )

        // 3. Fase de potencia pico (P): primero datos instantáneos, luego medias
        root.addFull(sectionText("Fase de potencia pico (P)"))
        root.addFull(subSectionText("Datos instantáneos (en tiempo real)"))
        root.addFull(
            optionBlock(
                label = "Pico P instantáneo",
                help = "Muestra los grados del tramo de mayor fuerza aplicada (pico de potencia) en el instante actual.",
                initial = prefs.showNowPpp,
                onChanged = { prefs.showNowPpp = it },
            ),
        )
        root.addFull(
            optionBlock(
                label = "Rango angular de pico P instantáneo",
                help = "Muestra entre paréntesis el ángulo de inicio y fin del pico de potencia instantáneo.",
                initial = prefs.showNowPppRange,
                onChanged = { prefs.showNowPppRange = it },
            ),
        )

        root.addFull(subSectionText("Datos medios de la sesión"))
        root.addFull(
            optionBlock(
                label = "Media pico P",
                help = "Muestra el valor medio acumulado de los grados del pico de potencia durante toda la salida.",
                initial = prefs.showAvgPpp,
                onChanged = { prefs.showAvgPpp = it },
            ),
        )
        root.addFull(
            optionBlock(
                label = "Rango angular de media pico P",
                help = "Muestra entre paréntesis el ángulo medio de inicio y fin acumulado del pico de potencia.",
                initial = prefs.showAvgPppRange,
                onChanged = { prefs.showAvgPppRange = it },
            ),
        )

        // 4. Avisos en rojo por pierna
        root.addFull(sectionText("Avisos en rojo por pierna (0 = desactivado)"))

        pcoLeftLabel = thresholdTitle("")
        root.addFull(pcoLeftLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPcoLeftMaxMm = (prefs.warnPcoLeftMaxMm - 1).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPcoLeftMaxMm = (prefs.warnPcoLeftMaxMm + 1).coerceAtMost(20); refreshThresholds() },
                onResetZero = { prefs.warnPcoLeftMaxMm = 0; refreshThresholds() },
            ),
        )

        pcoRightLabel = thresholdTitle("")
        root.addFull(pcoRightLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPcoRightMaxMm = (prefs.warnPcoRightMaxMm - 1).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPcoRightMaxMm = (prefs.warnPcoRightMaxMm + 1).coerceAtMost(20); refreshThresholds() },
                onResetZero = { prefs.warnPcoRightMaxMm = 0; refreshThresholds() },
            ),
        )

        ppLeftLabel = thresholdTitle("")
        root.addFull(ppLeftLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPpLeftTolerancePct = (prefs.warnPpLeftTolerancePct - 5).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPpLeftTolerancePct = (prefs.warnPpLeftTolerancePct + 5).coerceAtMost(100); refreshThresholds() },
                onResetZero = { prefs.warnPpLeftTolerancePct = 0; refreshThresholds() },
            ),
        )

        ppRightLabel = thresholdTitle("")
        root.addFull(ppRightLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPpRightTolerancePct = (prefs.warnPpRightTolerancePct - 5).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPpRightTolerancePct = (prefs.warnPpRightTolerancePct + 5).coerceAtMost(100); refreshThresholds() },
                onResetZero = { prefs.warnPpRightTolerancePct = 0; refreshThresholds() },
            ),
        )

        pppLeftLabel = thresholdTitle("")
        root.addFull(pppLeftLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPppLeftTolerancePct = (prefs.warnPppLeftTolerancePct - 5).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPppLeftTolerancePct = (prefs.warnPppLeftTolerancePct + 5).coerceAtMost(100); refreshThresholds() },
                onResetZero = { prefs.warnPppLeftTolerancePct = 0; refreshThresholds() },
            ),
        )

        pppRightLabel = thresholdTitle("")
        root.addFull(pppRightLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPppRightTolerancePct = (prefs.warnPppRightTolerancePct - 5).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPppRightTolerancePct = (prefs.warnPppRightTolerancePct + 5).coerceAtMost(100); refreshThresholds() },
                onResetZero = { prefs.warnPppRightTolerancePct = 0; refreshThresholds() },
            ),
        )

        root.addFull(
            bodyText(
                "Por qué se marcan estos rangos predeterminados (0 = desactivado por pierna):\n\n" +
                    "• PCO (5 mm por defecto): el apoyo de referencia suele centrarse cerca de 0 mm y mantenerse " +
                    "dentro de unos ±5 mm; salirse de ahí suele relacionarse con posición de cala, factor Q o apoyo lateral.\n\n" +
                    "• Fase de potencia FP (15 % sobre 170°–210°): el arco propulsor habitual ronda 170°–210°; un 15 % " +
                    "de margen evita falsos avisos por pequeñas variaciones normales de pedalada.\n\n" +
                    "• Fase de potencia pico P (25 % sobre 45°–85°): el pico es un arco más corto y variable segundo a " +
                    "segundo que la FP total, por lo que requiere un margen algo mayor.\n\n" +
                    "• Ajuste por pierna: configurar cada pierna por separado permite respetar adaptaciones morfológicas, " +
                    "asimetrías o posicionamientos de cala indicados en biomecánica sin generar avisos falsos en esa pierna.",
                quiet = true,
            ).apply {
                setPadding(0, dpi(12), 0, dpi(8))
                setLineSpacing(dp(2f), 1.15f)
            },
        )

        setContentView(ScrollView(this).apply { addView(root) })
        refreshThresholds()
    }

    private fun subSectionText(title: String): TextView = bodyText(title).apply {
        textSize = 16f
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        setPadding(0, dpi(10), 0, dpi(2))
    }

    private fun optionBlock(
        label: String,
        help: String,
        initial: Boolean,
        onChanged: (Boolean) -> Unit,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dpi(6), 0, dpi(8))
        val cb = CheckBox(this@FieldSettingsActivity).apply {
            text = label
            textSize = 15f
            setTextColor(uiTheme().text)
            isChecked = initial
            setOnCheckedChangeListener { _, checked -> onChanged(checked) }
        }
        val desc = bodyText(help, quiet = true).apply {
            setPadding(dpi(24), dpi(2), 0, dpi(2))
        }
        addView(cb)
        addView(desc)
    }

    private fun thresholdTitle(text: String): TextView = bodyText(text).apply {
        setPadding(0, dpi(10), 0, dpi(4))
    }

    private fun equalStepButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        maxLines = 1
        gravity = Gravity.CENTER
        setTextColor(Color.BLACK)
        setPadding(dpi(4), dpi(4), dpi(4), dpi(4))
        setOnClickListener { onClick() }
    }

    private fun thresholdControls(
        onMinus: () -> Unit,
        onPlus: () -> Unit,
        onResetZero: () -> Unit,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val gap = dpi(4)
        val btnH = dpi(42)
        val pMinus = LinearLayout.LayoutParams(0, btnH, 1f).apply { rightMargin = gap }
        val pPlus = LinearLayout.LayoutParams(0, btnH, 1f).apply { leftMargin = gap; rightMargin = gap }
        val pZero = LinearLayout.LayoutParams(0, btnH, 1f).apply { leftMargin = gap }
        addView(equalStepButton("-", onMinus), pMinus)
        addView(equalStepButton("+", onPlus), pPlus)
        addView(equalStepButton("0 (Off)", onResetZero), pZero)
    }

    private fun formatPcoLine(side: String, maxMm: Int): String =
        if (maxMm == 0) "PCO $side: desactivado (0 mm)"
        else "PCO $side: aviso si supera ±$maxMm mm"

    private fun formatArcLine(title: String, side: String, pct: Int, minDeg: Double, maxDeg: Double): String {
        if (pct == 0) return "$title $side: desactivado (0 %)"
        val factor = pct / 100.0
        val low = (minDeg * (1.0 - factor)).toInt()
        val high = (maxDeg * (1.0 + factor)).toInt()
        return "$title $side: ±$pct % (rango ${low}°–${high}°)"
    }

    private fun refreshThresholds() {
        val t = prefs.warningThresholds()
        pcoLeftLabel.text = formatPcoLine("Izq", t.pcoLeftMaxMm)
        pcoRightLabel.text = formatPcoLine("Der", t.pcoRightMaxMm)
        ppLeftLabel.text = formatArcLine("FP", "Izq", t.ppLeftTolerancePct, WarningThresholds.STANDARD_PP_MIN_DEG, WarningThresholds.STANDARD_PP_MAX_DEG)
        ppRightLabel.text = formatArcLine("FP", "Der", t.ppRightTolerancePct, WarningThresholds.STANDARD_PP_MIN_DEG, WarningThresholds.STANDARD_PP_MAX_DEG)
        pppLeftLabel.text = formatArcLine("Pico P", "Izq", t.pppLeftTolerancePct, WarningThresholds.STANDARD_PPP_MIN_DEG, WarningThresholds.STANDARD_PPP_MAX_DEG)
        pppRightLabel.text = formatArcLine("Pico P", "Der", t.pppRightTolerancePct, WarningThresholds.STANDARD_PPP_MIN_DEG, WarningThresholds.STANDARD_PPP_MAX_DEG)
    }
}