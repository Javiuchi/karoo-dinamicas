package es.dinamicas.karoo

import es.dinamicas.karoo.ant.AntPages
import es.dinamicas.karoo.ant.RiderPosition
import es.dinamicas.karoo.data.AngleMean
import es.dinamicas.karoo.data.Angles
import es.dinamicas.karoo.data.LogRow
import es.dinamicas.karoo.data.RideStore
import es.dinamicas.karoo.data.RollingWindow
import es.dinamicas.karoo.data.SegmentStats
import es.dinamicas.karoo.data.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicsLogicTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun parsesLeftForceAngle() {
        // 0xE1: inicio 8 brads (11.25°), fin 136 brads (191.25°), pico 40..96 brads (56.25°..135°)
        val p = AntPages.parseForceAngle(bytes(0xE1, 5, 8, 136, 40, 96, 0xFF, 0xFF))!!
        assertEquals(true, p.isLeft)
        assertEquals(11.25, p.startDeg!!, 1e-9)
        assertEquals(191.25, p.endDeg!!, 1e-9)
        assertEquals(56.25, p.peakStartDeg!!, 1e-9)
        assertEquals(135.0, p.peakEndDeg!!, 1e-9)
    }

    @Test
    fun invalidAnglePairIsNull() {
        val p = AntPages.parseForceAngle(bytes(0xE0, 1, 0xC0, 0xC0, 0xC0, 0xC0, 0, 0))!!
        assertEquals(false, p.isLeft)
        assertNull(p.startDeg)
        assertNull(p.peakStartDeg)
    }

    @Test
    fun parsesPedalPosition() {
        // posición de pie (bits 6-7 = 2), cadencia 90, PCO der. -3, izq. +4
        val p = AntPages.parsePedalPosition(bytes(0xE2, 1, 0x80, 90, 0xFD, 4, 0xFF, 0xFF))!!
        assertEquals(RiderPosition.STANDING, p.position)
        assertEquals(90, p.cadenceRpm)
        assertEquals(-3, p.rightPcoMm)
        assertEquals(4, p.leftPcoMm)
        assertEquals(1, p.position.fitValue)
    }

    @Test
    fun invalidPcoIsNull() {
        val p = AntPages.parsePedalPosition(bytes(0xE2, 1, 0x00, 0xFF, 0x80, 0x80, 0xFF, 0xFF))!!
        assertNull(p.leftPcoMm)
        assertNull(p.rightPcoMm)
        assertNull(p.cadenceRpm)
        assertEquals(RiderPosition.SEATED, p.position)
    }

    @Test
    fun parsesPowerOnlyAndBalance() {
        val p = AntPages.parsePowerOnly(bytes(0x10, 7, 0x80 or 52, 88, 0, 0, 0x2C, 0x01))!!
        assertEquals(300, p.powerW)
        assertEquals(88, p.cadenceRpm)
        assertEquals(52, p.balanceRightPct)
    }

    @Test
    fun arcWrapsThrough360() {
        assertEquals(40.0, AntPages.arc(340.0, 20.0)!!, 1e-9)
        assertEquals(190.0, Angles(10.0, 200.0).arc, 1e-9)
    }

    @Test
    fun circularMeanAcrossZero() {
        val m = AngleMean()
        m.add(350.0)
        m.add(10.0)
        val v = m.mean()!!
        assertTrue("media $v", v < 0.001 || v > 359.999)
    }

    @Test
    fun segmentCountsStandingAndTime() {
        val st = SegmentStats()
        fun s(pos: RiderPosition, power: Int) = Snapshot(0L, powerW = power, cadenceRpm = 80, position = pos, pcoLeftMm = 2, pcoRightMm = -2)
        repeat(10) { st.add(s(RiderPosition.SEATED, 200)) }
        repeat(5) { st.add(s(RiderPosition.STANDING, 400)) }
        repeat(10) { st.add(s(RiderPosition.SEATED, 200)) }
        st.add(s(RiderPosition.TRANSITION_TO_STANDING, 350))
        st.add(s(RiderPosition.STANDING, 380))
        st.add(Snapshot(0L)) // sin pedaleo: cuenta como grabado, no como pedaleo
        val sum = st.summary()
        assertEquals(28, sum.recordedS)
        assertEquals(27, sum.pedalingS)
        assertEquals(20, sum.seatedS)
        assertEquals(7, sum.standingS)
        assertEquals(2, sum.standCount)
        assertEquals(200.0, sum.avgPowerSeated!!, 1e-9)
        assertEquals(400, sum.maxPowerStanding)
        assertEquals(2.0, sum.pcoLeft!!, 1e-9)
    }

    @Test
    fun rollingWindowAveragesOnlyPedaling() {
        val w = RollingWindow(3)
        w.add(Snapshot(1, powerW = 100, ppLeft = Angles(10.0, 190.0)))
        w.add(Snapshot(2, powerW = 200, ppLeft = Angles(20.0, 200.0)))
        w.add(Snapshot(3))
        val a = w.average()!!
        assertEquals(150, a.powerW)
        assertEquals(15.0, a.ppLeft!!.start, 1e-6)
        assertEquals(195.0, a.ppLeft!!.end, 1e-6)
        w.add(Snapshot(4)); w.add(Snapshot(5)); w.add(Snapshot(6))
        assertNull(w.average())
    }

    @Test
    fun csvRowRoundTrip() {
        val snap = Snapshot(
            timeMs = 1_700_000_000_000, powerW = 250, cadenceRpm = 90, balanceRightPct = 51,
            position = RiderPosition.STANDING, pcoLeftMm = 3, pcoRightMm = -1,
            ppLeft = Angles(11.3, 191.3), pppLeft = Angles(56.3, 135.0),
            ppRight = Angles(15.0, 200.0), pppRight = null, teLeft = 78.5, teRight = null, psLeft = 22.0, psRight = 23.5,
        )
        val line = RideStore.formatRow(LogRow(42, 1, snap))
        val back = RideStore.parseRow(line)
        assertNotNull(back)
        assertEquals(42, back!!.elapsedS)
        assertEquals(1, back.lap)
        assertEquals(snap.powerW, back.snap.powerW)
        assertEquals(snap.position, back.snap.position)
        assertEquals(snap.pcoRightMm, back.snap.pcoRightMm)
        assertEquals(snap.ppLeft!!.start, back.snap.ppLeft!!.start, 0.05)
        assertNull(back.snap.pppRight)
        assertNull(back.snap.teRight)
        assertEquals(23.5, back.snap.psRight!!, 1e-9)
    }
}
