package es.dinamicas.karoo.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Media circular de ángulos en grados (350° y 10° dan 0°, no 180°). */
class AngleMean {
    private var s = 0.0
    private var c = 0.0
    var count = 0
        private set

    fun add(deg: Double) {
        val r = Math.toRadians(deg)
        s += sin(r)
        c += cos(r)
        count++
    }

    fun mean(): Double? {
        if (count == 0) return null
        val d = Math.toDegrees(atan2(s, c))
        return (d + 360.0) % 360.0
    }

    fun clear() {
        s = 0.0; c = 0.0; count = 0
    }
}

class AnglesMean {
    private val start = AngleMean()
    private val end = AngleMean()

    fun add(a: Angles?) {
        if (a == null) return
        start.add(a.start)
        end.add(a.end)
    }

    fun mean(): Angles? {
        val s = start.mean() ?: return null
        val e = end.mean() ?: return null
        return Angles(s, e)
    }

    val count: Int get() = start.count
}

class Mean {
    var sum = 0.0
        private set
    var count = 0
        private set

    fun add(v: Double?) {
        if (v == null || v.isNaN()) return
        sum += v
        count++
    }

    fun add(v: Int?) = add(v?.toDouble())

    fun mean(): Double? = if (count == 0) null else sum / count
}

/** Histograma de PCO de -20 a +20 mm (los valores fuera de rango van a los extremos). */
class PcoHistogram {
    val bins = IntArray(BINS)

    fun add(mm: Int?) {
        if (mm == null) return
        bins[(mm + RANGE).coerceIn(0, BINS - 1)]++
    }

    /** Desviación típica en mm (dispersión del punto de apoyo). */
    fun stdDev(): Double? {
        val n = bins.sum()
        if (n < 2) return null
        var m = 0.0
        for (i in bins.indices) m += (i - RANGE) * bins[i].toDouble()
        m /= n
        var v = 0.0
        for (i in bins.indices) v += bins[i] * ((i - RANGE) - m) * ((i - RANGE) - m)
        return sqrt(v / (n - 1))
    }

    companion object {
        const val RANGE = 20
        const val BINS = 2 * RANGE + 1
    }
}

/** Resumen de un tramo (actividad completa o vuelta). Todo lo que se muestra y se escribe en el FIT. */
data class SegmentSummary(
    val recordedS: Int = 0,
    val pedalingS: Int = 0,
    val seatedS: Int = 0,
    val standingS: Int = 0,
    val standCount: Int = 0,
    val ppLeft: Angles? = null,
    val pppLeft: Angles? = null,
    val ppRight: Angles? = null,
    val pppRight: Angles? = null,
    val pcoLeft: Double? = null,
    val pcoRight: Double? = null,
    val pcoLeftSd: Double? = null,
    val pcoRightSd: Double? = null,
    val teLeft: Double? = null,
    val teRight: Double? = null,
    val psLeft: Double? = null,
    val psRight: Double? = null,
    val avgPower: Double? = null,
    val avgPowerSeated: Double? = null,
    val avgPowerStanding: Double? = null,
    val maxPowerSeated: Int? = null,
    val maxPowerStanding: Int? = null,
    val avgCadenceSeated: Double? = null,
    val avgCadenceStanding: Double? = null,
    val pcoHistLeft: IntArray = IntArray(PcoHistogram.BINS),
    val pcoHistRight: IntArray = IntArray(PcoHistogram.BINS),
) {
    /** Porcentaje del tiempo con posición conocida que se ha ido de pie. */
    val standingPct: Double?
        get() {
            val total = seatedS + standingS
            return if (total == 0) null else 100.0 * standingS / total
        }

    val hasDynamics: Boolean
        get() = ppLeft != null || ppRight != null || pcoLeft != null || pcoRight != null || seatedS + standingS > 0
}

/** Acumulador segundo a segundo de un tramo. */
class SegmentStats {
    private var recordedS = 0
    private var pedalingS = 0
    private var seatedS = 0
    private var standingS = 0
    private var standCount = 0
    private var lastStanding: Boolean? = null

    private val ppL = AnglesMean()
    private val pppL = AnglesMean()
    private val ppR = AnglesMean()
    private val pppR = AnglesMean()
    private val pcoL = Mean()
    private val pcoR = Mean()
    private val histL = PcoHistogram()
    private val histR = PcoHistogram()
    private val teL = Mean()
    private val teR = Mean()
    private val psL = Mean()
    private val psR = Mean()
    private val power = Mean()
    private val powerSeated = Mean()
    private val powerStanding = Mean()
    private val cadSeated = Mean()
    private val cadStanding = Mean()
    private var maxSeated: Int? = null
    private var maxStanding: Int? = null

    /** Añade un segundo grabado. */
    fun add(s: Snapshot) {
        recordedS++
        if (!s.pedaling) return
        pedalingS++
        power.add(s.powerW)
        ppL.add(s.ppLeft)
        pppL.add(s.pppLeft)
        ppR.add(s.ppRight)
        pppR.add(s.pppRight)
        pcoL.add(s.pcoLeftMm)
        pcoR.add(s.pcoRightMm)
        histL.add(s.pcoLeftMm)
        histR.add(s.pcoRightMm)
        teL.add(s.teLeft)
        teR.add(s.teRight)
        psL.add(s.psLeft)
        psR.add(s.psRight)
        val pos = s.position ?: return
        val standing = pos.isStanding
        if (standing) {
            standingS++
            powerStanding.add(s.powerW)
            cadStanding.add(s.cadenceRpm)
            s.powerW?.let { maxStanding = max(maxStanding ?: 0, it) }
            if (lastStanding == false || lastStanding == null) standCount++
        } else {
            seatedS++
            powerSeated.add(s.powerW)
            cadSeated.add(s.cadenceRpm)
            s.powerW?.let { maxSeated = max(maxSeated ?: 0, it) }
        }
        lastStanding = standing
    }

    fun summary(): SegmentSummary = SegmentSummary(
        recordedS = recordedS,
        pedalingS = pedalingS,
        seatedS = seatedS,
        standingS = standingS,
        standCount = standCount,
        ppLeft = ppL.mean(),
        pppLeft = pppL.mean(),
        ppRight = ppR.mean(),
        pppRight = pppR.mean(),
        pcoLeft = pcoL.mean(),
        pcoRight = pcoR.mean(),
        pcoLeftSd = histL.stdDev(),
        pcoRightSd = histR.stdDev(),
        teLeft = teL.mean(),
        teRight = teR.mean(),
        psLeft = psL.mean(),
        psRight = psR.mean(),
        avgPower = power.mean(),
        avgPowerSeated = powerSeated.mean(),
        avgPowerStanding = powerStanding.mean(),
        maxPowerSeated = maxSeated,
        maxPowerStanding = maxStanding,
        avgCadenceSeated = cadSeated.mean(),
        avgCadenceStanding = cadStanding.mean(),
        pcoHistLeft = histL.bins.copyOf(),
        pcoHistRight = histR.bins.copyOf(),
    )
}

/** Ventana deslizante de los últimos N segundos para las medias de 3 s y 10 s de los campos en vivo. */
class RollingWindow(private val seconds: Int) {
    private val items = ArrayDeque<Snapshot>()

    fun add(s: Snapshot) {
        items.addLast(s)
        while (items.size > seconds) items.removeFirst()
    }

    fun clear() = items.clear()

    /** Media de los segundos con pedaleo dentro de la ventana; null si no hay datos. */
    fun average(): Snapshot? {
        val pedaling = items.filter { it.pedaling }
        if (pedaling.isEmpty()) return null
        val ppL = AnglesMean()
        val pppL = AnglesMean()
        val ppR = AnglesMean()
        val pppR = AnglesMean()
        val pcoL = Mean()
        val pcoR = Mean()
        val teL = Mean()
        val teR = Mean()
        val psL = Mean()
        val psR = Mean()
        val pw = Mean()
        val cad = Mean()
        val bal = Mean()
        for (s in pedaling) {
            ppL.add(s.ppLeft); pppL.add(s.pppLeft); ppR.add(s.ppRight); pppR.add(s.pppRight)
            pcoL.add(s.pcoLeftMm); pcoR.add(s.pcoRightMm)
            teL.add(s.teLeft); teR.add(s.teRight); psL.add(s.psLeft); psR.add(s.psRight)
            pw.add(s.powerW); cad.add(s.cadenceRpm); bal.add(s.balanceRightPct)
        }
        val last = pedaling.last()
        return Snapshot(
            timeMs = last.timeMs,
            powerW = pw.mean()?.roundToInt(),
            cadenceRpm = cad.mean()?.roundToInt(),
            balanceRightPct = bal.mean()?.roundToInt(),
            position = last.position,
            pcoLeftMm = pcoL.mean()?.roundToInt(),
            pcoRightMm = pcoR.mean()?.roundToInt(),
            ppLeft = ppL.mean(),
            pppLeft = pppL.mean(),
            ppRight = ppR.mean(),
            pppRight = pppR.mean(),
            teLeft = teL.mean(),
            teRight = teR.mean(),
            psLeft = psL.mean(),
            psRight = psR.mean(),
        )
    }
}
