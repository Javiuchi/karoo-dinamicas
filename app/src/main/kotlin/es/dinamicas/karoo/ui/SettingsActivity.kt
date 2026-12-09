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

/** Elección del medidor ANT+ y ajustes de grabación. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var current: TextView
    private lateinit var results: LinearLayout
    private lateinit var scanButton: android.widget.Button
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
                "1. En el Karoo, vincula los Assioma por Bluetooth (Sensores › Añadir › Bluetooth). Así el Karoo " +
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
        root.addFull(bodyText("Pedalea un poco durante la búsqueda: los Assioma solo emiten despiertos.", quiet = true))

        root.addFull(sectionText("Fichero FIT"))
        val tePs = CheckBox(this).apply {
            text = "Escribir eficacia del par y suavidad en los campos estándar del FIT"
            isChecked = prefs.writeNativeTePs
            setOnCheckedChangeListener { _, checked -> prefs.writeNativeTePs = checked }
        }
        root.addFull(tePs)
        root.addFull(
            bodyText(
                "Con los pedales por Bluetooth, el Karoo no recibe estos dos datos; la extensión los lee por ANT+ " +
                    "y los graba. Desmárcalo solo si el Karoo ya los graba por su cuenta.",
                quiet = true,
            ),
        )
        root.addFull(
            bodyText(
                "La fase de potencia se graba como campos de desarrollador. Para verla como gráfica nativa en " +
                    "Garmin Connect, pasa el FIT por el conversor (tools/conversor-fit.html del proyecto) antes de subirlo.",
                quiet = true,
            ),
        )

        setContentView(ScrollView(this).apply { addView(root) })
        refreshCurrent()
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
