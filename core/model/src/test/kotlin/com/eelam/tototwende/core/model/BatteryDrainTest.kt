package com.eelam.tototwende.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryDrainTest {
    private val hour = 3_600_000L

    @Test
    fun `projects drain over two hours from full`() {
        // 100 -> 85 in 1 h = 15 %/h -> 70% left after 2 h.
        val s = BatteryDrain.summarize(100, 85, hour, chargingSeen = false)
        assertEquals(15.0, s.pctPerHour!!, 1e-9)
        assertEquals(70.0, s.projectedRemainingPct!!, 1e-9)
        assertEquals(BatteryVerdict.PASS, s.verdict)
    }

    @Test
    fun `fails when projection is at or below 40 percent`() {
        // 30 %/h -> 40% left: not above 40, so fail.
        val s = BatteryDrain.summarize(90, 60, hour, chargingSeen = false)
        assertEquals(40.0, s.projectedRemainingPct!!, 1e-9)
        assertEquals(BatteryVerdict.FAIL, s.verdict)
    }

    @Test
    fun `charging at any point means not judged`() {
        val s = BatteryDrain.summarize(80, 90, hour, chargingSeen = true)
        assertEquals(BatteryVerdict.NOT_JUDGED, s.verdict)
        assertEquals(BatteryNotJudgedReason.CHARGING, s.notJudgedReason)
        assertEquals(-10, s.usedPct)
        assertEquals(0.0, s.pctPerHour!!, 1e-9)
    }

    @Test
    fun `short rides are not judged`() {
        val s = BatteryDrain.summarize(100, 99, 10 * 60_000L, chargingSeen = false)
        assertEquals(BatteryNotJudgedReason.TOO_SHORT, s.notJudgedReason)
    }

    @Test
    fun `missing level is not judged`() {
        val s = BatteryDrain.summarize(100, null, hour, chargingSeen = false)
        assertEquals(BatteryNotJudgedReason.UNKNOWN_LEVEL, s.notJudgedReason)
        assertNull(s.projectedRemainingPct)
    }
}
