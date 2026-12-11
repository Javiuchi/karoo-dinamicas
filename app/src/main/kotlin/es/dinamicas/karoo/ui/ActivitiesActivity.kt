package es.dinamicas.karoo.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import es.dinamicas.karoo.data.RideStore
import es.dinamicas.karoo.data.RideSummary
import es.dinamicas.karoo.render.DynamicsPainter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Listado de actividades registradas por la extensión. */
class ActivitiesActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vertical()
        root.addFull(titleText("Actividades"))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addFull(list)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refreshList()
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
                    startActivity(Intent(this@ActivitiesActivity, RideDetailActivity::class.java).putExtra(RideDetailActivity.EXTRA_ID, r.id))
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
}