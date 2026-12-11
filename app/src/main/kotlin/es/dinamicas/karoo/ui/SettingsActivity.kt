package es.dinamicas.karoo.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import es.dinamicas.karoo.ant.AntScanner
import es.dinamicas.karoo.ant.FoundMeter
import es.dinamicas.karoo.data.AntController
import es.dinamicas.karoo.data.Prefs
import es.dinamicas.karoo.data.WarningThresholds

/** Elección del medidor ANT+, ajustes de avisos en rojo y grabación. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var current: TextView
    private lateinit var results: LinearLayout
    private lateinit var scanButton: android.widget.Button
    private lateinit var pcoThresholdLabel: TextView
    private lateinit var ppThresholdLabel: TextView
    private lateinit var pppThresholdLabel: TextView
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

        root.addFull(sectionText("Avisos en rojo (umbrales)"))
        pcoThresholdLabel = bodyText("")
        root.addFull(pcoThresholdLabel)
        root.addFull(
            thresholdControls(
                onMinus = {
                    prefs.warnPcoMaxMm = (prefs.warnPcoMaxMm - 1).coerceAtLeast(0)
                    refreshThresholds()
                },
                onPlus = {
                    prefs.warnPcoMaxMm = (prefs.warnPcoMaxMm + 1).coerceAtMost(20)
                    refreshThresholds()
                },
                onResetZero = {
                    prefs.warnPcoMaxMm = 0
                    refreshThresholds()
                },
            ),
        )

        ppThresholdLabel = bodyText("")
        root.addFull(ppThresholdLabel)
        root.addFull(
            thresholdControls(
                onMinus = {
                    prefs.warnPpTolerancePct = (prefs.warnPpTolerancePct - 5).coerceAtLeast(0)
                    refreshThresholds()
                },
                onPlus = {
                    prefs.warnPpTolerancePct = (prefs.warnPpTolerancePct + 5).coerceAtMost(100)
                    refreshThresholds()
                },
                onResetZero = {
                    prefs.warnPpTolerancePct = 0
                    refreshThresholds()
                },
            ),
        )

        pppThresholdLabel = bodyText("")
        root.addFull(pppThresholdLabel)
        root.addFull(
            thresholdControls(
                onMinus = {
                    prefs.warnPppTolerancePct = (prefs.warnPppTolerancePct - 5).coerceAtLeast(0)
                    refreshThresholds()
                },
                onPlus = {
                    prefs.warnPppTolerancePct = (prefs.warnPppTolerancePct + 5).coerceAtMost(100)
                    refreshThresholds()
                },
                onResetZero = {
                    prefs.warnPppTolerancePct = 0
                    refreshThresholds()
                },
            ),
        )

        root.addFull(
            bodyText(
                "Por qué se marcan estos valores predeterminados (0 = desactivado):\n" +
                    "• PCO instantáneo (5 mm): el apoyo de referencia suele centrarse cerca de 0 mm y mantenerse " +
                    "en torno a ±5 mm; salirse de ese margen suele asociarse a cala, factor Q o apoyo lateral.\n" +
                    "• Fase de potencia FP (15 % sobre 170°–210°): el arco propulsor habitual ronda 170°–210°; un 15 % " +
                    "de margen evita falsos avisos por oscilaciones leves de cada pedalada.\n" +
                    "• Fase de potencia pico P (25 % sobre 45°–85°): el pico es un arco más corto y variable segundo a " +
                    "segundo que la FP total, por lo que requiere un margen algo mayor para avisar solo ante cambios claros.\n" +
                    "Ajústalos a tu preferencia o pon en 0 el umbral que quieras desactivar.",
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

    private fun refreshThresholds() {
        val t = prefs.warningThresholds()
        pcoThresholdLabel.text = if (t.pcoMaxMm == 0) {
            "PCO instantáneo: desactivado (0 mm)"
        } else {
            "PCO instantáneo: aviso si supera ±${t.pcoMaxMm} mm"
        }

        val ppFactor = t.ppTolerancePct / 100.0
        val ppLow = (WarningThresholds.STANDARD_PP_MIN_DEG * (1.0 - ppFactor)).toInt()
        val ppHigh = (WarningThresholds.STANDARD_PP_MAX_DEG * (1.0 + ppFactor)).toInt()
        ppThresholdLabel.text = if (t.ppTolerancePct == 0) {
            "Fase de potencia FP: desactivado (0 %)"
        } else {
            "Fase de potencia FP: ±${t.ppTolerancePct} % (rango ${ppLow}°–${ppHigh}°)"
        }

        val pppFactor = t.pppTolerancePct / 100.0
        val pppLow = (WarningThresholds.STANDARD_PPP_MIN_DEG * (1.0 - pppFactor)).toInt()
        val pppHigh = (WarningThresholds.STANDARD_PPP_MAX_DEG * (1.0 + pppFactor)).toInt()
        pppThresholdLabel.text = if (t.pppTolerancePct == 0) {
            "Fase de potencia pico P: desactivado (0 %)"
        } else {
            "Fase de potencia pico P: ±${t.pppTolerancePct} % (rango ${pppLow}°–${pppHigh}°)"
        }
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