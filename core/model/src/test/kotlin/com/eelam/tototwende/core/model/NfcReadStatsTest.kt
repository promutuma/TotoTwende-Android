package com.eelam.tototwende.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NfcReadStatsTest {
    private val config = NfcTestConfig(targetTaps = 10)

    private fun read(
        at: Long,
        uid: String = "04a1b2c3d4e580",
        ms: Double = 40.0,
        success: Boolean = true,
    ) = NfcAttempt.Read(
        NfcTagRead(
            atEpochMillis = at,
            uidHex = uid,
            techs = listOf("NfcA", "MifareUltralight"),
            sak = 0,
            atqaHex = "4400",
            readMillis = ms,
            success = success,
            error = if (success) null else "TagLostException",
        ),
    )

    @Test
    fun passesWhenEveryTapReadsFast() {
        val attempts = (0 until 10).map { read(at = it * 5_000L) }
        val summary = NfcReadStats.summarize(attempts, config)
        assertEquals(NfcTestResult.PASS, summary.result)
        assertEquals(1.0, summary.successRate!!, 0.0)
        assertEquals(1, summary.uniqueCards)
        assertEquals(0, summary.rapidRepeats)
    }

    @Test
    fun missesAndFailedExchangesCountAgainstFirstTapSuccess() {
        val attempts = (0 until 8).map { read(at = it * 5_000L) } +
            read(at = 50_000, success = false) +
            NfcAttempt.Missed(atEpochMillis = 55_000)
        val summary = NfcReadStats.summarize(attempts, config)
        assertEquals(10, summary.attempts)
        assertEquals(8, summary.successfulReads)
        assertEquals(1, summary.failedReads)
        assertEquals(1, summary.missed)
        assertEquals(0.8, summary.successRate!!, 1e-9)
        assertEquals(listOf(NfcTestFailReason.SUCCESS_RATE_BELOW_TARGET), summary.failReasons)
    }

    @Test
    fun failsOnSlowReadsUsingP95OfSuccessfulReadsOnly() {
        val attempts = (0 until 9).map { read(at = it * 5_000L, ms = 30.0) } + read(at = 50_000, ms = 800.0)
        val summary = NfcReadStats.summarize(attempts, config)
        assertEquals(800.0, summary.readP95Millis!!, 0.0)
        assertTrue(NfcTestFailReason.READ_TIME_P95_ABOVE_TARGET in summary.failReasons)
    }

    @Test
    fun incompleteBelowTargetTaps() {
        val summary = NfcReadStats.summarize(listOf(read(at = 0)), config)
        assertEquals(listOf(NfcTestFailReason.INCOMPLETE), summary.failReasons)
    }

    @Test
    fun emptyTestHasNoRate() {
        val summary = NfcReadStats.summarize(emptyList(), config)
        assertNull(summary.successRate)
        assertEquals(NfcTestResult.FAIL, summary.result)
    }

    @Test
    fun countsRapidRepeatsPerCard() {
        val attempts = listOf(
            read(at = 0, uid = "aa000001"),
            read(at = 1_000, uid = "aa000001"), // repeat within 3 s
            read(at = 1_500, uid = "aa000002"), // different card
            read(at = 9_000, uid = "aa000001"), // long after
        )
        val summary = NfcReadStats.summarize(attempts, config)
        assertEquals(1, summary.rapidRepeats)
        assertEquals(2, summary.uniqueCards)
    }

    @Test
    fun flagsRandomUidCards() {
        val random = read(at = 0, uid = "08a1b2c3").read
        assertTrue(random.randomUid)
        assertFalse(read(at = 0, uid = "04a1b2c3d4e580").read.randomUid)
        assertFalse(read(at = 0, uid = "1a2b3c4d").read.randomUid)

        val attempts = (0 until 10).map { read(at = it * 5_000L, uid = "08a1b2c3") }
        assertEquals(
            listOf(NfcTestFailReason.RANDOM_UID_CARD),
            NfcReadStats.summarize(attempts, config).failReasons,
        )
    }
}
