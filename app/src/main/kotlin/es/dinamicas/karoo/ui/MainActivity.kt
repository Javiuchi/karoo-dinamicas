package es.dinamicas.karoo.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import es.dinamicas.karoo.ant.AntLinkStatus
import es.dinamicas.karoo.data.AntController
import es.dinamicas.karoo.data.Prefs
import es.dinamicas.karoo.data.RideStore
import es.dinamicas.karoo.data.RideSummary
import es.dinamicas.karoo.extension.FullBottomModeStore
import es.dinamicas.karoo.render.DynamicsPainter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pantalla principal: prueba en vivo de los pedales, ajustes y lista de actividades. */
class MainActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var liveJob: Job? = null
    private lateinit var list: LinearLayout
    private lateinit var status: android.widget.TextView
    private lateinit var live: LiveFieldView
    private var liveOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vertical()
        root.addFull(titleText("Dinámicas de ciclismo"))
        status = bodyText("", quiet = true)
        root.addFull(status)

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val settings = actionButton("Pedales y ajustes") { startActivity(Intent(this, SettingsActivity::class.java)) }
        val test = actionButton("Probar en vivo") { toggleLive() }
        buttons.addView(settings, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(test, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addFull(buttons)

        live = LiveFieldView(this).apply {
            visibility = View.GONE
            setOnClickListener { FullBottomModeStore.toggle() }
        }
        root.addFull(live, dpi(380))

        root.addFull(sectionText("Actividades"))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addFull(list)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        refreshList()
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
                launch {
                    AntController.live.collect { st ->
                        live.state = st
                        if (st.status == AntLinkStatus.TRACKING) refreshStatus()
                    }
                }
                launch {
                    FullBottomModeStore.mode.collect {
                        live.invalidate()
                    }
                }
            }
        } else {
            liveJob?.cancel()
            liveJob = null
            AntController.release(HOLDER)
            live.visibility = View.GONE
        }
    }

    private fun refreshList() {
        list.removeAllViews()
        val rides = RideStore(this).list()
        if (rides.isEmpty()) {
            list.addFull(centered("Todavía no hay actividades. Añade los campos de Dinámicas a un perfil y sal a rodar."))
            return
        }
        val fmt = SimpleDateFormat("EEE d MMM yyyy, HH:mm", Locale.forLanguageTag("es-ES"))
        for (r in rides) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dpi(8), 0, dpi(8))
                isClickable = true
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, RideDetailActivity::class.java).putExtra(RideDetailActivity.EXTRA_ID, r.id))
                }
                setOnLongClickListener {
                    confirmDelete(r)
                    true
                }
            }
            val title = fmt.format(Date(r.startMs)).replaceFirstChar { it.uppercase() } +
                if (r.finished) "" else "  (en curso)"
            row.addFull(bodyText(title).apply { textSize = 17f })
            row.addFull(bodyText(rideLine(r), quiet = true))
            list.addFull(row)
        }
        list.addFull(centered("Mantén pulsada una actividad para borrarla."))
    }

    private fun rideLine(r: RideSummary): String {
        val a = r.activity
        val parts = mutableListOf(DynamicsPainter.duration(a.recordedS))
        if (a.ppLeft != null || a.ppRight != null) {
            parts += "FP ${DynamicsPainter.deg(a.ppLeft?.arc)}/${DynamicsPainter.deg(a.ppRight?.arc)}"
        }
        if (a.pcoLeft != null || a.pcoRight != null) {
            parts += "PCO ${a.pcoLeft?.let { String.format(Locale.US, "%+.0f", it) } ?: "—"}/${a.pcoRight?.let { String.format(Locale.US, "%+.0f", it) } ?: "—"} mm"
        }
        a.standingPct?.let { parts += String.format(Locale.US, "de pie %.0f %%", it) }
        if (!a.hasDynamics) parts += "sin datos de dinámicas"
        return parts.joinToString(" · ")
    }

    private fun confirmDelete(r: RideSummary) {
        AlertDialog.Builder(this)
            .setMessage("¿Borrar esta actividad del registro de la extensión? El FIT del Karoo no se toca.")
            .setPositiveButton("Borrar") { _, _ ->
                RideStore(this).delete(r.id)
                refreshList()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    companion object {
        private const val HOLDER = "main-live"
    }
}