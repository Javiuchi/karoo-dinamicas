package es.dinamicas.karoo.extension

import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.Angles
import es.dinamicas.karoo.data.SegmentSummary
import es.dinamicas.karoo.data.Snapshot
import io.hammerhead.karooext.models.DeveloperField
import io.hammerhead.karooext.models.FieldValue
import io.hammerhead.karooext.models.WriteEventMesg
import io.hammerhead.karooext.models.WriteToRecordMesg
import io.hammerhead.karooext.models.WriteToSessionMesg
import kotlin.math.roundToInt

/**
 * Campos FIT que escribe la extensión.
 *
 * Nativos (números del perfil FIT de Garmin): los entienden Garmin Connect, Intervals.icu, Runalyze, etc.
 *  - record 67/68  left_pco / right_pco (mm)
 *  - record 43-46  eficacia del par y suavidad (opcional: con los pedales por Bluetooth el Karoo no las graba)
 *  - event 44      rider_position_change (marcador, dato = rider_position_type)
 *  - session 112-115 tiempo de pie, veces de pie, PCO medio
 *  - session 101-104 eficacia del par y suavidad medias (opcional)
 *
 * La fase de potencia (record 69-72, session 116-119) es una LISTA de ángulos en el perfil FIT y karoo-ext
 * solo escribe valores escalares, así que va en developer fields (un campo por ángulo). El conversor de
 * tools/conversor-fit.html los pasa a los campos nativos antes de subir el fichero a Garmin Connect.
 * Los números de developer field son API pública una vez publicada la app: no renumerar.
 */
object FitFields {
    // Tipos base FIT
    private const val UINT8: Short = 2
    private const val UINT16: Short = 132
    private const val UINT32: Short = 134
    private const val FLOAT32: Short = 136

    // Campos nativos
    const val REC_LEFT_TE = 43
    const val REC_RIGHT_TE = 44
    const val REC_LEFT_PS = 45
    const val REC_RIGHT_PS = 46
    const val REC_LEFT_PCO = 67
    const val REC_RIGHT_PCO = 68
    const val SES_AVG_LEFT_TE = 101
    const val SES_AVG_RIGHT_TE = 102
    const val SES_AVG_LEFT_PS = 103
    const val SES_AVG_RIGHT_PS = 104
    const val SES_TIME_STANDING = 112
    const val SES_STAND_COUNT = 113
    const val SES_AVG_LEFT_PCO = 114
    const val SES_AVG_RIGHT_PCO = 115
    const val EVENT_RIDER_POSITION_CHANGE: Short = 44
    const val EVENT_TYPE_MARKER: Short = 3
    const val EVENT_DATA = 3

    private fun dev(num: Int, name: String, units: String, type: Short = FLOAT32) =
        DeveloperField(fieldDefinitionNumber = num.toShort(), fitBaseTypeId = type, fieldName = name, units = units)

    // Developer fields de record (por segundo)
    val L_PP_START = dev(0, "left_power_phase_start", "degrees")
    val L_PP_END = dev(1, "left_power_phase_end", "degrees")
    val L_PPP_START = dev(2, "left_power_phase_peak_start", "degrees")
    val L_PPP_END = dev(3, "left_power_phase_peak_end", "degrees")
    val R_PP_START = dev(4, "right_power_phase_start", "degrees")
    val R_PP_END = dev(5, "right_power_phase_end", "degrees")
    val R_PPP_START = dev(6, "right_power_phase_peak_start", "degrees")
    val R_PPP_END = dev(7, "right_power_phase_peak_end", "degrees")
    val RIDER_POSITION = dev(8, "rider_position", "", UINT8)

    // Developer fields de session (resumen)
    val S_L_PP_START = dev(9, "avg_left_power_phase_start", "degrees")
    val S_L_PP_END = dev(10, "avg_left_power_phase_end", "degrees")
    val S_L_PPP_START = dev(11, "avg_left_power_phase_peak_start", "degrees")
    val S_L_PPP_END = dev(12, "avg_left_power_phase_peak_end", "degrees")
    val S_R_PP_START = dev(13, "avg_right_power_phase_start", "degrees")
    val S_R_PP_END = dev(14, "avg_right_power_phase_end", "degrees")
    val S_R_PPP_START = dev(15, "avg_right_power_phase_peak_start", "degrees")
    val S_R_PPP_END = dev(16, "avg_right_power_phase_peak_end", "degrees")
    val S_TIME_SEATED = dev(17, "time_seated", "s", UINT32)
    val S_AVG_POWER_SEATED = dev(18, "avg_power_seated", "watts", UINT16)
    val S_AVG_POWER_STANDING = dev(19, "avg_power_standing", "watts", UINT16)
    val S_AVG_CADENCE_SEATED = dev(20, "avg_cadence_seated", "rpm", UINT8)
    val S_AVG_CADENCE_STANDING = dev(21, "avg_cadence_standing", "rpm", UINT8)

    private fun MutableList<FieldValue>.addAngles(a: Angles?, start: DeveloperField, end: DeveloperField) {
        if (a == null) return
        add(FieldValue(start, a.start))
        add(FieldValue(end, a.end))
    }

    /** Valores del mensaje record de este segundo, o null si no hay nada que escribir. */
    fun record(s: Snapshot, writeTePs: Boolean): WriteToRecordMesg? {
        val v = mutableListOf<FieldValue>()
        s.pcoLeftMm?.let { v.add(FieldValue(REC_LEFT_PCO, it.toDouble())) }
        s.pcoRightMm?.let { v.add(FieldValue(REC_RIGHT_PCO, it.toDouble())) }
        if (writeTePs) {
            s.teLeft?.let { v.add(FieldValue(REC_LEFT_TE, it)) }
            s.teRight?.let { v.add(FieldValue(REC_RIGHT_TE, it)) }
            s.psLeft?.let { v.add(FieldValue(REC_LEFT_PS, it)) }
            s.psRight?.let { v.add(FieldValue(REC_RIGHT_PS, it)) }
        }
        v.addAngles(s.ppLeft, L_PP_START, L_PP_END)
        v.addAngles(s.pppLeft, L_PPP_START, L_PPP_END)
        v.addAngles(s.ppRight, R_PP_START, R_PP_END)
        v.addAngles(s.pppRight, R_PPP_START, R_PPP_END)
        s.position?.let { v.add(FieldValue(RIDER_POSITION, it.fitValue.toDouble())) }
        return if (v.isEmpty()) null else WriteToRecordMesg(v)
    }

    /** Evento nativo de cambio de posición (como los Edge). */
    fun positionEvent(p: RiderPosition): WriteEventMesg = WriteEventMesg(
        event = EVENT_RIDER_POSITION_CHANGE,
        eventType = EVENT_TYPE_MARKER,
        values = listOf(FieldValue(EVENT_DATA, p.fitValue.toDouble())),
    )

    /** Valores del resumen de la actividad (último escrito = el que queda). */
    fun session(sum: SegmentSummary, writeTePs: Boolean): WriteToSessionMesg? {
        if (!sum.hasDynamics && sum.teLeft == null) return null
        val v = mutableListOf<FieldValue>()
        if (sum.seatedS + sum.standingS > 0) {
            v.add(FieldValue(SES_TIME_STANDING, sum.standingS.toDouble()))
            v.add(FieldValue(SES_STAND_COUNT, sum.standCount.toDouble()))
            v.add(FieldValue(S_TIME_SEATED, sum.seatedS.toDouble()))
        }
        sum.pcoLeft?.let { v.add(FieldValue(SES_AVG_LEFT_PCO, it.roundToInt().toDouble())) }
        sum.pcoRight?.let { v.add(FieldValue(SES_AVG_RIGHT_PCO, it.roundToInt().toDouble())) }
        if (writeTePs) {
            sum.teLeft?.let { v.add(FieldValue(SES_AVG_LEFT_TE, it)) }
            sum.teRight?.let { v.add(FieldValue(SES_AVG_RIGHT_TE, it)) }
            sum.psLeft?.let { v.add(FieldValue(SES_AVG_LEFT_PS, it)) }
            sum.psRight?.let { v.add(FieldValue(SES_AVG_RIGHT_PS, it)) }
        }
        v.addAngles(sum.ppLeft, S_L_PP_START, S_L_PP_END)
        v.addAngles(sum.pppLeft, S_L_PPP_START, S_L_PPP_END)
        v.addAngles(sum.ppRight, S_R_PP_START, S_R_PP_END)
        v.addAngles(sum.pppRight, S_R_PPP_START, S_R_PPP_END)
        sum.avgPowerSeated?.let { v.add(FieldValue(S_AVG_POWER_SEATED, it.roundToInt().toDouble())) }
        sum.avgPowerStanding?.let { v.add(FieldValue(S_AVG_POWER_STANDING, it.roundToInt().toDouble())) }
        sum.avgCadenceSeated?.let { v.add(FieldValue(S_AVG_CADENCE_SEATED, it.roundToInt().toDouble())) }
        sum.avgCadenceStanding?.let { v.add(FieldValue(S_AVG_CADENCE_STANDING, it.roundToInt().toDouble())) }
        return if (v.isEmpty()) null else WriteToSessionMesg(v)
    }
}
