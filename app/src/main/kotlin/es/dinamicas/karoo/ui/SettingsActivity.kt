package es.dinamicas.karoo.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import es.dinamicas.karoo.ant.AntScanner
import es.dinamicas.karoo.ant.FoundMeter
import es.dinamicas.karoo.data.AntController
import es.dinamicas.karoo.data.Prefs
import es.dinamicas.karoo.data.WarningThresholds

/** Elección del medidor ANT+, visibilidad de campos, umbrales por pierna y grabación. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var current: TextView
    private lateinit var results: LinearLayout
    private lateinit var scanButton: android.widget.Button
    private lateinit var pcoLeftLabel: TextView
    private lateinit var pcoRightLabel: TextView
    private lateinit var ppLeftLabel: TextView
    private lateinit var ppRightLabel: TextView
    private lateinit var pppLeftLabel: TextView
    private lateinit var pppRightLabel: TextView
    private var scanner: AntScanner? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = vertical()
        root.addFull(titleText("Pedales y ajustes"))

        root.addFull(sectionText("Cómo vincular los pedales"))
        root.addFull(
            bodyText(
                "1. En el Karoo, vincula los pedales por Bluetooth (Sensores › Añadir › Bluetooth). Así el Karoo " +
                    "recibe potencia, cadencia y balance.\n" +
                    "2. Si los tenías vinculados por ANT+, elimina ese sensor: la radio ANT+ debe quedar libre para " +
                    "esta extensión, que lee por ANT+ las dinámicas.\n" +
                    "3. Elige aquí tu medidor (o deja el modo automático) y añade los campos de «Dinámicas de ciclismo» " +
                    "a una página del perfil.",
            ),
        )

        root.addFull(sectionText("Medidor ANT+"))
        current = bodyText("")
        root.addFull(current)
        scanButton = actionButton("Buscar medidores") { toggleScan() }
        root.addFull(scanButton)
        root.addFull(
            actionButton("Usar el primero que se encuentre (automático)") {
                select(0)
            },
        )
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addFull(results)
        root.addFull(bodyText("Pedalea un poco durante la búsqueda: los pedales solo emiten despiertos.", quiet = true))

        root.addFull(sectionText("Fase de potencia: qué mostrar"))
        root.addFull(
            bodyText(
                "Marca o desmarca lo que quieras ver; el campo se redimensiona automáticamente al espacio disponible.",
                quiet = true,
            ),
        )
        root.addFull(toggleCheck("Gráficos de bielas (I / D)", prefs.showCranks) { prefs.showCranks = it })
        root.addFull(toggleCheck("FP instantánea", prefs.showNowPp) { prefs.showNowPp = it })
        root.addFull(toggleCheck("Rango de FP instantánea (paréntesis)", prefs.showNowPpRange) { prefs.showNowPpRange = it })
        root.addFull(toggleCheck("Pico P instantáneo", prefs.showNowPpp) { prefs.showNowPpp = it })
        root.addFull(toggleCheck("Rango de pico P instantáneo (paréntesis)", prefs.showNowPppRange) { prefs.showNowPppRange = it })
        root.addFull(toggleCheck("Media FP", prefs.showAvgPp) { prefs.showAvgPp = it })
        root.addFull(toggleCheck("Rango de media FP (paréntesis)", prefs.showAvgPpRange) { prefs.showAvgPpRange = it })
        root.addFull(toggleCheck("Media pico P", prefs.showAvgPpp) { prefs.showAvgPpp = it })
        root.addFull(toggleCheck("Rango de media pico P (paréntesis)", prefs.showAvgPppRange) { prefs.showAvgPppRange = it })

        root.addFull(sectionText("Avisos en rojo por pierna (0 = desactivado)"))

        pcoLeftLabel = bodyText("")
        root.addFull(pcoLeftLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPcoLeftMaxMm = (prefs.warnPcoLeftMaxMm - 1).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPcoLeftMaxMm = (prefs.warnPcoLeftMaxMm + 1).coerceAtMost(20); refreshThresholds() },
                onResetZero = { prefs.warnPcoLeftMaxMm = 0; refreshThresholds() },
            ),
        )

        pcoRightLabel = bodyText("")
        root.addFull(pcoRightLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPcoRightMaxMm = (prefs.warnPcoRightMaxMm - 1).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPcoRightMaxMm = (prefs.warnPcoRightMaxMm + 1).coerceAtMost(20); refreshThresholds() },
                onResetZero = { prefs.warnPcoRightMaxMm = 0; refreshThresholds() },
            ),
        )

        ppLeftLabel = bodyText("")
        root.addFull(ppLeftLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPpLeftTolerancePct = (prefs.warnPpLeftTolerancePct - 5).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPpLeftTolerancePct = (prefs.warnPpLeftTolerancePct + 5).coerceAtMost(100); refreshThresholds() },
                onResetZero = { prefs.warnPpLeftTolerancePct = 0; refreshThresholds() },
            ),
        )

        ppRightLabel = bodyText("")
        root.addFull(ppRightLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPpRightTolerancePct = (prefs.warnPpRightTolerancePct - 5).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPpRightTolerancePct = (prefs.warnPpRightTolerancePct + 5).coerceAtMost(100); refreshThresholds() },
                onResetZero = { prefs.warnPpRightTolerancePct = 0; refreshThresholds() },
            ),
        )

        pppLeftLabel = bodyText("")
        root.addFull(pppLeftLabel)
        root.addFull(
            thresholdControls(
                onMinus = { prefs.warnPppLeftTolerancePct = (prefs.warnPppLeftTolerancePct - 5).coerceAtLeast(0); refreshThresholds() },
                onPlus = { prefs.warnPppLeftTolerancePct = (prefs.warnPppLeftTolerancePct + 5).coerceAtMost(100); refreshThresholds() },
                onResetZero = { prefs.warnPppLeftTolerancePct = 0; refreshThresholds() },
            ),
        )

        pppRightLabel = bodyText("")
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
                "Por qué se marcan estos rangos predeterminados (0 = desactivado por pierna):\n" +
                    "• PCO (5 mm por defecto): el apoyo de referencia suele centrarse cerca de 0 mm y mantenerse " +
                    "dentro de unos ±5 mm; salirse de ahí suele relacionarse con posición de cala, factor Q o apoyo lateral.\n" +
                    "• Fase de potencia FP (15 % sobre 170°–210°): el arco propulsor habitual ronda 170°–210°; un 15 % " +
                    "de margen evita falsos avisos por pequeñas variaciones normales de pedalada.\n" +
                    "• Fase de potencia pico P (25 % sobre 45°–85°): el pico es un arco más corto y variable segundo a " +
                    "segundo que la FP total, por lo que requiere un margen algo mayor.\n" +
                    "Configurar cada pierna por separado permite respetar adaptaciones morfológicas, asimetrías o " +
                    "posicionamientos de cala indicados en biomecánica sin generar avisos falsos en esa pierna.",
                quiet = true,
            ),
        )

        root.addFull(sectionText("Fichero FIT"))
        root.addFull(
            bodyText(
                "Esta versión v2 se centra en fase de potencia, PCO y posición (sin eficacia del par ni suavidad) " +
                    "y escribe PCO y posición en campos FIT junto con los campos de desarrollador de fase de potencia.",
                quiet = true,
            ),
        )

        setContentView(ScrollView(this).apply { addView(root) })
        refreshCurrent()
        refreshThresholds()
    }

    private fun toggleCheck(label: String, initial: Boolean, onChanged: (Boolean) -> Unit): CheckBox =
        CheckBox(this).apply {
            text = label
            textSize = 15f
            setTextColor(uiTheme().text)
            isChecked = initial
            setPadding(0, dpi(4), 0, dpi(4))
            setOnCheckedChangeListener { _, checked -> onChanged(checked) }
        }

    private fun thresholdControls(
        onMinus: () -> Unit,
        onPlus: () -> Unit,
        onResetZero: () -> Unit,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(actionButton("-", onMinus), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(actionButton("+", onPlus), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(actionButton("Desact. (0)", onResetZero), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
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

    override fun onPause() {
        super.onPause()
        stopScan()
    }

    private fun refreshCurrent() {
        val dn = prefs.deviceNumber
        current.text = when {
            dn == 0 -> "Automático: se usará el primer medidor de potencia ANT+ que se encuentre."
            prefs.deviceAutoLearned -> "Medidor nº $dn (encontrado automáticamente)."
            else -> "Medidor nº $dn."
        }
    }

    private fun select(dn: Int) {
        prefs.deviceNumber = dn
        prefs.deviceAutoLearned = false
        stopScan()
        refreshCurrent()
        AntController.restart(this)
    }

    private fun toggleScan() {
        if (scanner != null) {
            stopScan()
            return
        }
        results.removeAllViews()
        results.addFull(bodyText("Buscando…", quiet = true))
        scanButton.text = "Detener búsqueda"
        scanner = AntScanner(
            this,
            onUpdate = { found -> main.post { showResults(found) } },
            onError = { msg -> main.post { results.removeAllViews(); results.addFull(bodyText(msg)) } },
        ).also { it.start() }
        main.postDelayed({ stopScan() }, SCAN_MS)
    }

    private fun stopScan() {
        main.removeCallbacksAndMessages(null)
        scanner?.stop()
        scanner = null
        if (::scanButton.isInitialized) scanButton.text = "Buscar medidores"
    }

    private fun showResults(found: Map<Int, FoundMeter>) {
        results.removeAllViews()
        for (m in found.values.sortedBy { it.deviceNumber }) {
            val extra = buildList {
                if (m.sendsDynamics) add("envía dinámicas")
                m.batteryStatus?.let { add("batería " + listOf("", "nueva", "buena", "correcta", "baja", "crítica")[it]) }
            }.joinToString(" · ")
            val text = if (extra.isEmpty()) m.label else "${m.label}\n$extra"
            results.addFull(actionButton(text) { select(m.deviceNumber) })
        }
    }

    companion object {
        private const val SCAN_MS = 30_000L
    }
}