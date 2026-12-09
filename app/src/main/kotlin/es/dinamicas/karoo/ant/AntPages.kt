package es.dinamicas.karoo.ant

/*
 * Decodificación de las páginas ANT+ del perfil de potencia (Bicycle Power, rev. 5.1, §17 Cycling Dynamics).
 * Adaptado de CyclingDynamicsParser de KPower (https://github.com/lockevod/Karoo-KPower), licencia MIT,
 * Copyright (c) 2024 Enderthor.
 *
 * Funciones puras: ByteArray(8) -> modelo, o null si la página no corresponde o el valor es inválido.
 */

/** Posición del ciclista tal y como la codifica ANT+ (bits 6-7 del byte 2 de la página 0xE2). */
enum class RiderPosition {
    SEATED, TRANSITION_TO_SEATED, STANDING, TRANSITION_TO_STANDING;

    /** Valor del tipo FIT rider_position_type: seated=0, standing=1, transition_to_seated=2, transition_to_standing=3. */
    val fitValue: Int
        get() = when (this) {
            SEATED -> 0
            STANDING -> 1
            TRANSITION_TO_SEATED -> 2
            TRANSITION_TO_STANDING -> 3
        }

    /** Para estadísticas: las transiciones cuentan con la posición a la que se va. */
    val isStanding: Boolean get() = this == STANDING || this == TRANSITION_TO_STANDING
}

data class PowerOnlyPage(val powerW: Int?, val cadenceRpm: Int?, val balanceRightPct: Int?)

data class TePsPage(val teLeftPct: Double?, val teRightPct: Double?, val psLeftPct: Double?, val psRightPct: Double?)

/** Ángulos en grados (0° = biela vertical arriba, en el sentido del pedaleo). */
data class ForceAnglePage(
    val isLeft: Boolean,
    val startDeg: Double?,
    val endDeg: Double?,
    val peakStartDeg: Double?,
    val peakEndDeg: Double?,
)

data class PedalPositionPage(
    val position: RiderPosition,
    val cadenceRpm: Int?,
    val leftPcoMm: Int?,
    val rightPcoMm: Int?,
)

data class ManufacturerPage(val manufacturerId: Int, val modelNumber: Int)

object AntPages {
    const val POWER_ONLY = 0x10
    const val TE_PS = 0x13
    const val RIGHT_FORCE_ANGLE = 0xE0
    const val LEFT_FORCE_ANGLE = 0xE1
    const val PEDAL_POSITION = 0xE2
    const val MANUFACTURER = 0x50
    const val BATTERY = 0x52

    /** Identificador de fabricante ANT+/FIT de Favero Electronics. */
    const val MANUFACTURER_FAVERO = 263

    private fun ByteArray.u(i: Int) = this[i].toInt() and 0xFF

    /** Ángulo ANT+ en brads (256 = 360°) a grados. */
    fun bradsToDeg(raw: Int): Double = raw * 360.0 / 256.0

    fun pageNumber(p: ByteArray): Int = if (p.isEmpty()) -1 else p.u(0)

    fun parsePowerOnly(p: ByteArray): PowerOnlyPage? {
        if (p.size < 8 || p.u(0) != POWER_ONLY) return null
        val balRaw = p.u(2)
        val cad = p.u(3)
        val pwr = (p.u(7) shl 8) or p.u(6)
        return PowerOnlyPage(
            powerW = if (pwr == 0xFFFF) null else pwr,
            cadenceRpm = if (cad == 0xFF) null else cad,
            // Bit 7 a 1 = el porcentaje (bits 0-6) es del pedal derecho. Si está a 0, el lado es indeterminado.
            balanceRightPct = if (balRaw == 0xFF || (balRaw and 0x80) == 0) null
            else (balRaw and 0x7F).takeIf { it <= 100 },
        )
    }

    fun parseTePs(p: ByteArray): TePsPage? {
        if (p.size < 8 || p.u(0) != TE_PS) return null
        fun pct(i: Int) = p.u(i).let { if (it == 0xFF) null else it * 0.5 }
        val psR = p.u(5)
        return TePsPage(
            teLeftPct = pct(2),
            teRightPct = pct(3),
            psLeftPct = pct(4),
            // 0xFE = suavidad combinada (en el byte 4); no es un valor del lado derecho.
            psRightPct = if (psR == 0xFF || psR == 0xFE) null else psR * 0.5,
        )
    }

    fun parseForceAngle(p: ByteArray): ForceAnglePage? {
        if (p.size < 8) return null
        val page = p.u(0)
        if (page != LEFT_FORCE_ANGLE && page != RIGHT_FORCE_ANGLE) return null
        // 0xC0 en los DOS ángulos de un par = inválido. Un 0xC0 suelto es un 270° legítimo.
        fun pair(a: Int, b: Int): Pair<Double?, Double?> {
            val x = p.u(a)
            val y = p.u(b)
            return if (x == 0xC0 && y == 0xC0) null to null else bradsToDeg(x) to bradsToDeg(y)
        }
        val (start, end) = pair(2, 3)
        val (pStart, pEnd) = pair(4, 5)
        return ForceAnglePage(page == LEFT_FORCE_ANGLE, start, end, pStart, pEnd)
    }

    fun parsePedalPosition(p: ByteArray): PedalPositionPage? {
        if (p.size < 8 || p.u(0) != PEDAL_POSITION) return null
        val pos = when ((p.u(2) shr 6) and 0x03) {
            1 -> RiderPosition.TRANSITION_TO_SEATED
            2 -> RiderPosition.STANDING
            3 -> RiderPosition.TRANSITION_TO_STANDING
            else -> RiderPosition.SEATED
        }
        val cad = p.u(3)
        // PCO en mm con signo; -128 = inválido.
        fun pco(i: Int) = p[i].toInt().let { if (it == -128) null else it }
        return PedalPositionPage(
            position = pos,
            cadenceRpm = if (cad == 0xFF) null else cad,
            rightPcoMm = pco(4),
            leftPcoMm = pco(5),
        )
    }

    fun parseManufacturer(p: ByteArray): ManufacturerPage? {
        if (p.size < 8 || p.u(0) != MANUFACTURER) return null
        return ManufacturerPage(manufacturerId = (p.u(5) shl 8) or p.u(4), modelNumber = (p.u(7) shl 8) or p.u(6))
    }

    /** Página común 82: estado de batería en los bits 4-6 del byte 7 (1 nueva … 5 crítica). */
    fun parseBatteryStatus(p: ByteArray): Int? {
        if (p.size < 8 || p.u(0) != BATTERY) return null
        return ((p.u(7) shr 4) and 0x07).takeIf { it in 1..5 }
    }

    /** Arco en grados recorrido de [start] a [end] en el sentido del pedaleo (pasa por 360 si hace falta). */
    fun arc(start: Double?, end: Double?): Double? =
        if (start == null || end == null) null else ((end - start) % 360.0 + 360.0) % 360.0
}
