package es.dinamicas.karoo.data

import es.dinamicas.karoo.ant.AntPages
import es.dinamicas.karoo.ant.RiderPosition

/** Par de ángulos de biela en grados (inicio y fin de un arco). */
data class Angles(val start: Double, val end: Double) {
    /** Amplitud del arco en grados, en el sentido del pedaleo. */
    val arc: Double get() = AntPages.arc(start, end) ?: 0.0
}

/**
 * Lectura instantánea de los pedales (valores con menos de unos segundos de antigüedad; el resto, null).
 * Es lo que se graba cada segundo y lo que alimenta las medias.
 */
data class Snapshot(
    val timeMs: Long,
    val powerW: Int? = null,
    val cadenceRpm: Int? = null,
    val balanceRightPct: Int? = null,
    val position: RiderPosition? = null,
    val pcoLeftMm: Int? = null,
    val pcoRightMm: Int? = null,
    val ppLeft: Angles? = null,
    val pppLeft: Angles? = null,
    val ppRight: Angles? = null,
    val pppRight: Angles? = null,
    val teLeft: Double? = null,
    val teRight: Double? = null,
    val psLeft: Double? = null,
    val psRight: Double? = null,
) {
    /** Se considera pedaleo si hay potencia o cadencia positivas. */
    val pedaling: Boolean
        get() = (powerW ?: 0) > 0 || (cadenceRpm ?: 0) > 0

    val hasDynamics: Boolean
        get() = ppLeft != null || ppRight != null || pcoLeftMm != null || pcoRightMm != null || position != null

    companion object {
        val EMPTY = Snapshot(0L)
    }
}
