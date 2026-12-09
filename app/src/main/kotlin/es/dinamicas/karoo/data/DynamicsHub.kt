package es.dinamicas.karoo.data

import es.dinamicas.karoo.ant.AntLinkStatus
import es.dinamicas.karoo.ant.AntPages
import es.dinamicas.karoo.ant.RiderPosition

/**
 * Últimos valores recibidos de los pedales, con su hora de llegada. Thread-safe: las páginas llegan por el
 * hilo del ANT y las lecturas se hacen desde los campos, la grabación y el FIT.
 */
object DynamicsHub {
    private class Timed<T>(val value: T, val atMs: Long)

    private val lock = Any()
    private var power: Timed<Int>? = null
    private var cadence: Timed<Int>? = null
    private var balance: Timed<Int>? = null
    private var position: Timed<RiderPosition>? = null
    private var pcoL: Timed<Int>? = null
    private var pcoR: Timed<Int>? = null
    private var ppL: Timed<Angles>? = null
    private var pppL: Timed<Angles>? = null
    private var ppR: Timed<Angles>? = null
    private var pppR: Timed<Angles>? = null
    private var teL: Timed<Double>? = null
    private var teR: Timed<Double>? = null
    private var psL: Timed<Double>? = null
    private var psR: Timed<Double>? = null

    @Volatile var status: AntLinkStatus = AntLinkStatus.STOPPED
    @Volatile var batteryStatus: Int? = null
    @Volatile var manufacturerId: Int? = null
    @Volatile var lastDynamicsPageMs: Long = 0L

    fun reset() = synchronized(lock) {
        power = null; cadence = null; balance = null; position = null
        pcoL = null; pcoR = null; ppL = null; pppL = null; ppR = null; pppR = null
        teL = null; teR = null; psL = null; psR = null
        lastDynamicsPageMs = 0L
    }

    /** Procesa una página ANT+ de 8 bytes. */
    fun onPayload(p: ByteArray, now: Long = System.currentTimeMillis()) {
        when (AntPages.pageNumber(p)) {
            AntPages.POWER_ONLY -> AntPages.parsePowerOnly(p)?.let { d ->
                synchronized(lock) {
                    d.powerW?.let { power = Timed(it, now) }
                    d.cadenceRpm?.let { cadence = Timed(it, now) }
                    d.balanceRightPct?.let { balance = Timed(it, now) }
                }
            }
            AntPages.TE_PS -> AntPages.parseTePs(p)?.let { d ->
                synchronized(lock) {
                    d.teLeftPct?.let { teL = Timed(it, now) }
                    d.teRightPct?.let { teR = Timed(it, now) }
                    d.psLeftPct?.let { psL = Timed(it, now) }
                    d.psRightPct?.let { psR = Timed(it, now) }
                }
            }
            AntPages.LEFT_FORCE_ANGLE, AntPages.RIGHT_FORCE_ANGLE -> AntPages.parseForceAngle(p)?.let { d ->
                lastDynamicsPageMs = now
                val pp = if (d.startDeg != null && d.endDeg != null) Angles(d.startDeg, d.endDeg) else null
                val ppp = if (d.peakStartDeg != null && d.peakEndDeg != null) Angles(d.peakStartDeg, d.peakEndDeg) else null
                synchronized(lock) {
                    if (d.isLeft) {
                        pp?.let { ppL = Timed(it, now) }
                        ppp?.let { pppL = Timed(it, now) }
                    } else {
                        pp?.let { ppR = Timed(it, now) }
                        ppp?.let { pppR = Timed(it, now) }
                    }
                }
            }
            AntPages.PEDAL_POSITION -> AntPages.parsePedalPosition(p)?.let { d ->
                lastDynamicsPageMs = now
                synchronized(lock) {
                    position = Timed(d.position, now)
                    d.leftPcoMm?.let { pcoL = Timed(it, now) }
                    d.rightPcoMm?.let { pcoR = Timed(it, now) }
                    d.cadenceRpm?.let { if (cadence == null || now - cadence!!.atMs > STALE_MS) cadence = Timed(it, now) }
                }
            }
            AntPages.MANUFACTURER -> AntPages.parseManufacturer(p)?.let { manufacturerId = it.manufacturerId }
            AntPages.BATTERY -> AntPages.parseBatteryStatus(p)?.let { batteryStatus = it }
        }
    }

    /** Valores vigentes ahora mismo (los que tienen más de [STALE_MS] se descartan). */
    fun snapshot(now: Long = System.currentTimeMillis()): Snapshot = synchronized(lock) {
        fun <T> Timed<T>?.fresh(maxAge: Long = STALE_MS): T? = this?.takeIf { now - it.atMs <= maxAge }?.value
        Snapshot(
            timeMs = now,
            powerW = power.fresh(),
            cadenceRpm = cadence.fresh(),
            balanceRightPct = balance.fresh(),
            position = position.fresh(POSITION_STALE_MS),
            pcoLeftMm = pcoL.fresh(),
            pcoRightMm = pcoR.fresh(),
            ppLeft = ppL.fresh(),
            pppLeft = pppL.fresh(),
            ppRight = ppR.fresh(),
            pppRight = pppR.fresh(),
            teLeft = teL.fresh(),
            teRight = teR.fresh(),
            psLeft = psL.fresh(),
            psRight = psR.fresh(),
        )
    }

    /** Las páginas de Dinámicas solo llegan mientras se pedalea; 3 s sin ellas = dato caducado. */
    const val STALE_MS = 3_000L
    const val POSITION_STALE_MS = 5_000L
}
