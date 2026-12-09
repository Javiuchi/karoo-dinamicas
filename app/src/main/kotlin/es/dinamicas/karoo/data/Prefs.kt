package es.dinamicas.karoo.data

import android.content.Context
import android.content.SharedPreferences

/** Ajustes de la extensión. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("dinamicas", Context.MODE_PRIVATE)

    /** Número ANT+ del medidor. 0 = el primero que se encuentre. */
    var deviceNumber: Int
        get() = sp.getInt(KEY_DEVICE, 0)
        set(v) = sp.edit().putInt(KEY_DEVICE, v).apply()

    /** Si el número se aprendió solo (modo automático) en lugar de elegirse en la búsqueda. */
    var deviceAutoLearned: Boolean
        get() = sp.getBoolean(KEY_AUTO, false)
        set(v) = sp.edit().putBoolean(KEY_AUTO, v).apply()

    /** Escribir eficacia del par y suavidad en los campos FIT estándar (43-46 y 101-104). */
    var writeNativeTePs: Boolean
        get() = sp.getBoolean(KEY_TEPS, true)
        set(v) = sp.edit().putBoolean(KEY_TEPS, v).apply()

    /** Carrera en curso (para continuarla si el sistema reinicia la extensión a mitad de ruta). */
    var currentRideId: Long
        get() = sp.getLong(KEY_CURRENT, 0L)
        set(v) = sp.edit().putLong(KEY_CURRENT, v).apply()

    companion object {
        private const val KEY_DEVICE = "device_number"
        private const val KEY_AUTO = "device_auto"
        private const val KEY_TEPS = "write_native_te_ps"
        private const val KEY_CURRENT = "current_ride"
    }
}
