package es.dinamicas.karoo.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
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
    private lateinit var status: android.widget.TextView
    private lateinit var live: LiveFieldView
    private var liveOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vertical()
        root.addFull(titleText("Dinámicas de ciclismo"))
        status = bodyText("", quiet = true)
        root.addFull(status)

        val btnH = dpi(68)
        val gap = dpi(4)

        fun equalMenuButton(label: String, onClick: () -> Unit): Button =
            actionButton(label, onClick).apply {
                minHeight = btnH
                minimumHeight = btnH
                gravity = Gravity.CENTER
            }

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(
            equalMenuButton("Detección de pedales") {
                startActivity(Intent(this, SettingsActivity::class.java))
            },
            LinearLayout.LayoutParams(0, btnH, 1f).apply { rightMargin = gap },
        )
        row1.addView(
            equalMenuButton("Campos de fase de potencia") {
                startActivity(Intent(this, PhaseFieldsActivity::class.java))
            },
            LinearLayout.LayoutParams(0, btnH, 1f).apply { leftMargin = gap },
        )
        root.addFull(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(
            equalMenuButton("Avisos de fuera de rango") {
                startActivity(Intent(this, WarningsActivity::class.java))
            },
            LinearLayout.LayoutParams(0, btnH, 1f).apply { rightMargin = gap },
        )
        row2.addView(
            equalMenuButton("Probar en vivo") { toggleLive() },
            LinearLayout.LayoutParams(0, btnH, 1f).apply { leftMargin = gap },
        )
        root.addFull(row2)

        val row3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row3.addView(
            equalMenuButton("Actividades") {
                startActivity(Intent(this, ActivitiesActivity::class.java))
            },
            LinearLayout.LayoutParams(0, btnH, 1f).apply { rightMargin = gap },
        )
        row3.addView(
            View(this),
            LinearLayout.LayoutParams(0, btnH, 1f).apply { leftMargin = gap },
        )
        root.addFull(row3)

        live = LiveFieldView(this).apply { visibility = View.GONE }
        root.addFull(live, dpi(380))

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
        }
    }

    companion object {
        private const val HOLDER = "main-live"
    }
}