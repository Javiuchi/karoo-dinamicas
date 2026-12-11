package es.dinamicas.karoo.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import es.dinamicas.karoo.ant.AntLinkStatus
import es.dinamicas.karoo.data.AntController
import es.dinamicas.karoo.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Pantalla principal: accesos iguales, prueba en vivo y acceso a actividades. */
class MainActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var liveJob: Job? = null
    private lateinit var status: TextView
    private lateinit var live: LiveFieldView
    private lateinit var liveHelp: TextView
    private var liveOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vertical()
        root.addFull(titleText("Dinámicas de ciclismo"))
        status = bodyText("", quiet = true)
        root.addFull(status)

        val btnH = dpi(72)
        val gap = dpi(4)

        fun equalMenuButton(label: String, onClick: () -> Unit): Button =
            actionButton(label, onClick).apply {
                minWidth = 0
                minimumWidth = 0
                minHeight = btnH
                minimumHeight = btnH
                maxLines = 2
                includeFontPadding = false
                gravity = Gravity.CENTER
                setPadding(dpi(6), dpi(4), dpi(6), dpi(4))
            }

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row1.addView(
            equalMenuButton("Detección pedales") {
                startActivity(Intent(this, SettingsActivity::class.java))
            },
            LinearLayout.LayoutParams(0, btnH, 1f).apply {
                rightMargin = gap
                topMargin = 0
                bottomMargin = 0
            },
        )
        row1.addView(
            equalMenuButton("Campos de FP") {
                startActivity(Intent(this, PhaseFieldsActivity::class.java))
            },
            LinearLayout.LayoutParams(0, btnH, 1f).apply {
                leftMargin = gap
                topMargin = 0
                bottomMargin = 0
            },
        )
        root.addFull(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row2.addView(
            equalMenuButton("Avisos rango") {
                startActivity(Intent(this, WarningsActivity::class.java))
            },
            LinearLayout.LayoutParams(0, btnH, 1f).apply {
                rightMargin = gap
                topMargin = 0
                bottomMargin = 0
            },
        )
        row2.addView(
            equalMenuButton("Probar en vivo") { toggleLive() },
            LinearLayout.LayoutParams(0, btnH, 1f).apply {
                leftMargin = gap
                topMargin = 0
                bottomMargin = 0
            },
        )
        root.addFull(row2)

        val actividadesBtn = equalMenuButton("Actividades") {
            startActivity(Intent(this, ActivitiesActivity::class.java))
        }
        root.addFull(actividadesBtn, btnH)

        live = LiveFieldView(this).apply { visibility = View.GONE }
        root.addFull(live, dpi(300))

        liveHelp = bodyText(
            "Guía de diagnóstico superior:\n\n" +
                "• ANT: estado del enlace ANT+ con los pedales (buscando / enganchado) y datos básicos de potencia (W) y cadencia (rpm).\n\n" +
                "• din:SI / din:NO: indica si el medidor está enviando páginas de dinámicas de ciclismo (Fase de Potencia, PCO y posición). Si pone din:NO, los gráficos de bielas y PCO no pueden dibujarse aún.\n\n" +
                "• p10, E0, E1, E2, otr: contadores de páginas/eventos ANT+ recibidos del medidor (por ejemplo, página 10 y eventos/páginas secundarias u otras tramas). Si suben al pedalear, el enlace ANT+ está vivo; si se quedan a 0 o no cambian, no llegan tramas nuevas.\n\n" +
                "• Qué revisar si no hay dinámicas o no conecta: 1) Pedalea unos segundos para despertar los pedales; 2) Comprueba que no estén ocupados por otro enlace ANT+ que bloquee o compita; 3) Verifica en «Detección pedales» el nº de medidor o deja el modo automático.",
            quiet = true,
        ).apply {
            visibility = View.GONE
            setPadding(0, dpi(6), 0, dpi(10))
            setLineSpacing(dpi(2).toFloat(), 1.15f)
        }
        root.addFull(liveHelp)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onPause() {
        super.onPause()
        if (liveOn) toggleLive()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun refreshStatus() {
        val p = Prefs(this)
        val dn = p.deviceNumber
        val device = if (dn == 0) "automático (el primer medidor ANT+ que se encuentre)" else "medidor ANT+ nº $dn"
        status.text = "Pedales: $device"
    }

    private fun toggleLive() {
        liveOn = !liveOn
        if (liveOn) {
            live.visibility = View.VISIBLE
            liveHelp.visibility = View.VISIBLE
            AntController.acquire(this, HOLDER)
            liveJob = scope.launch {
                AntController.live.collect { st ->
                    live.state = st
                    if (st.status == AntLinkStatus.TRACKING) refreshStatus()
                }
            }
        } else {
            liveJob?.cancel()
            liveJob = null
            AntController.release(HOLDER)
            live.visibility = View.GONE
            liveHelp.visibility = View.GONE
        }
    }

    companion object {
        private const val HOLDER = "main-live"
    }
}