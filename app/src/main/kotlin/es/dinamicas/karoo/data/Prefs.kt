package es.dinamicas.karoo.data

import android.content.Context
import android.content.SharedPreferences

/** Configuración granular de qué textos y gráficos se muestran en el campo de Fase de Potencia. */
data class PhaseDisplayConfig(
    val showCranks: Boolean = true,
    val showNowPp: Boolean = true,
    val showNowPpRange: Boolean = true,
    val showNowPpp: Boolean = true,
    val showNowPppRange: Boolean = true,
    val showAvgPp: Boolean = true,
    val showAvgPpRange: Boolean = true,
    val showAvgPpp: Boolean = true,
    val showAvgPppRange: Boolean = true,
) {
    val hasAnyNowText: Boolean get() = showNowPp || showNowPpp
    val hasAnyAvgText: Boolean get() = showAvgPp || showAvgPpp
}

/**
 * Umbrales de aviso en rojo independientes por pierna (0 = desactivado en esa pierna):
 * - [pcoLeftMaxMm] / [pcoRightMaxMm]: límite en mm (|PCO| > límite). Estándar de referencia: ±5 mm.
 * - [ppLeftTolerancePct] / [ppRightTolerancePct]: margen porcentual sobre el arco estándar de FP (170°–210°).
 * - [pppLeftTolerancePct] / [pppRightTolerancePct]: margen porcentual sobre el arco estándar de P (45°–85°).
 */
data class WarningThresholds(
    val pcoLeftMaxMm: Int = DEFAULT_PCO_MAX_MM,
    val pcoRightMaxMm: Int = DEFAULT_PCO_MAX_MM,
    val ppLeftTolerancePct: Int = DEFAULT_PP_TOLERANCE_PCT,
    val ppRightTolerancePct: Int = DEFAULT_PP_TOLERANCE_PCT,
    val pppLeftTolerancePct: Int = DEFAULT_PPP_TOLERANCE_PCT,
    val pppRightTolerancePct: Int = DEFAULT_PPP_TOLERANCE_PCT,
) {
    companion object {
        const val DEFAULT_PCO_MAX_MM = 5
        const val STANDARD_PP_CENTER_DEG = 190.0
        const val STANDARD_PP_MIN_DEG = 170.0
        const val STANDARD_PP_MAX_DEG = 210.0
        const val DEFAULT_PP_TOLERANCE_PCT = 15

        const val STANDARD_PPP_CENTER_DEG = 65.0
        const val STANDARD_PPP_MIN_DEG = 45.0
        const val STANDARD_PPP_MAX_DEG = 85.0
        const val DEFAULT_PPP_TOLERANCE_PCT = 25
    }
}

/** Ajustes de la extensión (variante v2 independiente). */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("dinamicas_v2", Context.MODE_PRIVATE)

    /** Número ANT+ del medidor. 0 = el primero que se encuentre. */
    var deviceNumber: Int
        get() = sp.getInt(KEY_DEVICE, 0)
        set(v) = sp.edit().putInt(KEY_DEVICE, v).apply()

    /** Si el número se aprendió solo (modo automático) en lugar de elegirse en la búsqueda. */
    var deviceAutoLearned: Boolean
        get() = sp.getBoolean(KEY_AUTO, false)
        set(v) = sp.edit().putBoolean(KEY_AUTO, v).apply()

    /** Carrera en curso (para continuarla si el sistema reinicia la extensión a mitad de ruta). */
    var currentRideId: Long
        get() = sp.getLong(KEY_CURRENT, 0L)
        set(v) = sp.edit().putLong(KEY_CURRENT, v).apply()

    var showCranks: Boolean
        get() = sp.getBoolean(KEY_SHOW_CRANKS, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_CRANKS, v).apply()

    var showNowPp: Boolean
        get() = sp.getBoolean(KEY_SHOW_NOW_PP, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_NOW_PP, v).apply()

    var showNowPpRange: Boolean
        get() = sp.getBoolean(KEY_SHOW_NOW_PP_RANGE, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_NOW_PP_RANGE, v).apply()

    var showNowPpp: Boolean
        get() = sp.getBoolean(KEY_SHOW_NOW_PPP, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_NOW_PPP, v).apply()

    var showNowPppRange: Boolean
        get() = sp.getBoolean(KEY_SHOW_NOW_PPP_RANGE, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_NOW_PPP_RANGE, v).apply()

    var showAvgPp: Boolean
        get() = sp.getBoolean(KEY_SHOW_AVG_PP, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_AVG_PP, v).apply()

    var showAvgPpRange: Boolean
        get() = sp.getBoolean(KEY_SHOW_AVG_PP_RANGE, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_AVG_PP_RANGE, v).apply()

    var showAvgPpp: Boolean
        get() = sp.getBoolean(KEY_SHOW_AVG_PPP, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_AVG_PPP, v).apply()

    var showAvgPppRange: Boolean
        get() = sp.getBoolean(KEY_SHOW_AVG_PPP_RANGE, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_AVG_PPP_RANGE, v).apply()

    var warnPcoLeftMaxMm: Int
        get() = sp.getInt(KEY_WARN_PCO_L_MM, sp.getInt(KEY_WARN_PCO_MM, WarningThresholds.DEFAULT_PCO_MAX_MM)).coerceAtLeast(0)
        set(v) = sp.edit().putInt(KEY_WARN_PCO_L_MM, v.coerceAtLeast(0)).apply()

    var warnPcoRightMaxMm: Int
        get() = sp.getInt(KEY_WARN_PCO_R_MM, sp.getInt(KEY_WARN_PCO_MM, WarningThresholds.DEFAULT_PCO_MAX_MM)).coerceAtLeast(0)
        set(v) = sp.edit().putInt(KEY_WARN_PCO_R_MM, v.coerceAtLeast(0)).apply()

    var warnPpLeftTolerancePct: Int
        get() = sp.getInt(KEY_WARN_PP_L_PCT, sp.getInt(KEY_WARN_PP_PCT, WarningThresholds.DEFAULT_PP_TOLERANCE_PCT)).coerceAtLeast(0)
        set(v) = sp.edit().putInt(KEY_WARN_PP_L_PCT, v.coerceAtLeast(0)).apply()

    var warnPpRightTolerancePct: Int
        get() = sp.getInt(KEY_WARN_PP_R_PCT, sp.getInt(KEY_WARN_PP_PCT, WarningThresholds.DEFAULT_PP_TOLERANCE_PCT)).coerceAtLeast(0)
        set(v) = sp.edit().putInt(KEY_WARN_PP_R_PCT, v.coerceAtLeast(0)).apply()

    var warnPppLeftTolerancePct: Int
        get() = sp.getInt(KEY_WARN_PPP_L_PCT, sp.getInt(KEY_WARN_PPP_PCT, WarningThresholds.DEFAULT_PPP_TOLERANCE_PCT)).coerceAtLeast(0)
        set(v) = sp.edit().putInt(KEY_WARN_PPP_L_PCT, v.coerceAtLeast(0)).apply()

    var warnPppRightTolerancePct: Int
        get() = sp.getInt(KEY_WARN_PPP_R_PCT, sp.getInt(KEY_WARN_PPP_PCT, WarningThresholds.DEFAULT_PPP_TOLERANCE_PCT)).coerceAtLeast(0)
        set(v) = sp.edit().putInt(KEY_WARN_PPP_R_PCT, v.coerceAtLeast(0)).apply()

    fun phaseDisplayConfig(): PhaseDisplayConfig = PhaseDisplayConfig(
        showCranks = showCranks,
        showNowPp = showNowPp,
        showNowPpRange = showNowPpRange,
        showNowPpp = showNowPpp,
        showNowPppRange = showNowPppRange,
        showAvgPp = showAvgPp,
        showAvgPpRange = showAvgPpRange,
        showAvgPpp = showAvgPpp,
        showAvgPppRange = showAvgPppRange,
    )

    fun warningThresholds(): WarningThresholds = WarningThresholds(
        pcoLeftMaxMm = warnPcoLeftMaxMm,
        pcoRightMaxMm = warnPcoRightMaxMm,
        ppLeftTolerancePct = warnPpLeftTolerancePct,
        ppRightTolerancePct = warnPpRightTolerancePct,
        pppLeftTolerancePct = warnPppLeftTolerancePct,
        pppRightTolerancePct = warnPppRightTolerancePct,
    )

    companion object {
        private const val KEY_DEVICE = "device_number"
        private const val KEY_AUTO = "device_auto"
        private const val KEY_CURRENT = "current_ride"

        private const val KEY_SHOW_CRANKS = "phase_show_cranks"
        private const val KEY_SHOW_NOW_PP = "phase_show_now_pp"
        private const val KEY_SHOW_NOW_PP_RANGE = "phase_show_now_pp_range"
        private const val KEY_SHOW_NOW_PPP = "phase_show_now_ppp"
        private const val KEY_SHOW_NOW_PPP_RANGE = "phase_show_now_ppp_range"
        private const val KEY_SHOW_AVG_PP = "phase_show_avg_pp"
        private const val KEY_SHOW_AVG_PP_RANGE = "phase_show_avg_pp_range"
        private const val KEY_SHOW_AVG_PPP = "phase_show_avg_ppp"
        private const val KEY_SHOW_AVG_PPP_RANGE = "phase_show_avg_ppp_range"

        private const val KEY_WARN_PCO_MM = "warn_pco_max_mm"
        private const val KEY_WARN_PP_PCT = "warn_pp_tolerance_pct"
        private const val KEY_WARN_PPP_PCT = "warn_ppp_tolerance_pct"

        private const val KEY_WARN_PCO_L_MM = "warn_pco_l_max_mm"
        private const val KEY_WARN_PCO_R_MM = "warn_pco_r_max_mm"
        private const val KEY_WARN_PP_L_PCT = "warn_pp_l_tolerance_pct"
        private const val KEY_WARN_PP_R_PCT = "warn_pp_r_tolerance_pct"
        private const val KEY_WARN_PPP_L_PCT = "warn_ppp_l_tolerance_pct"
        private const val KEY_WARN_PPP_R_PCT = "warn_ppp_r_tolerance_pct"
    }
}