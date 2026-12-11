package es.dinamicas.karoo.ui

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import es.dinamicas.karoo.data.Prefs

/** Selección de qué elementos y datos se muestran en el campo de Fase de Potencia (Power Phase). */
class PhaseFieldsActivity : Activity() {
    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = vertical()
        root.addFull(titleText("Campos de fase de potencia"))
        root.addFull(
            bodyText(
                "Estos ajustes afectan únicamente al campo de Fase de Potencia (Power Phase); no modifican " +
                    "el campo de PCO ni el de posición (Sentado / De pie). El diseño se redimensiona " +
                    "automáticamente según lo que marques o desmarques.",
                quiet = true,
            ),
        )

        // 1. Gráficos visuales
        root.addFull(sectionText("Gráficos de bielas"))
        root.addFull(
            optionBlock(
                label = "Gráficos de bielas (I / D)",
                help = "Muestra los círculos izquierdo y derecho con el arco exterior de fase (FP) y el arco interior de pico (P) en tiempo real.",
                initial = prefs.showCranks,
                onChanged = { prefs.showCranks = it },
            ),
        )

        // 2. Fase de potencia general (FP): primero instantáneos, luego medias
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

        // 3. Fase de potencia pico (P): primero instantáneos, luego medias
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

        setContentView(ScrollView(this).apply { addView(root) })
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
        val cb = CheckBox(this@PhaseFieldsActivity).apply {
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
}