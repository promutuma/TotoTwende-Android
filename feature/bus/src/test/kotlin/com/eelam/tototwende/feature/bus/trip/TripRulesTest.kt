package com.eelam.tototwende.feature.bus.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class TripRulesTest {
    private val window = 120_000L

    @Test
    fun `uid hash matches the server's HMAC of the uppercase hex UID`() {
        // Same as Go support/cards.UIDHash: the UID is uppercased before signing.
        val lower = UidHasher.hash("key", "04a1b2c3")
        assertEquals(UidHasher.hash("key", "04A1B2C3"), lower)
        assertEquals(64, lower.length)
        assertEquals(lower, lower.lowercase())
        // Known HMAC-SHA256 vector: key "key", empty message.
        assertEquals("5d5d139563c95b5967b9bd9a8c9b233a9dedb45072794cd232dc1b74832607d0", UidHasher.hash("key", ""))
    }

    @Test
    fun `first ok tap boards, the next alights, then boards again`() {
        val match = CardMatch.OnRoute("s1", trackable = true)
        val first = TapRules.decide(match, emptyList(), 0, window)
        assertEquals(TapDecision(LocalResult.OK, "s1", TapKind.BOARD), first)

        val prior = listOf(PriorTap("s1", TapKind.BOARD, LocalResult.OK, 0))
        assertEquals(TapKind.ALIGHT, TapRules.decide(match, prior, window + 1, window).kind)

        val prior2 = prior + PriorTap("s1", TapKind.ALIGHT, LocalResult.OK, window + 1)
        assertEquals(TapKind.BOARD, TapRules.decide(match, prior2, 3 * window, window).kind)
    }

    @Test
    fun `a second tap inside the window is a duplicate and changes nothing`() {
        val match = CardMatch.OnRoute("s1", trackable = true)
        val prior = listOf(PriorTap("s1", TapKind.BOARD, LocalResult.OK, 1_000))
        val again = TapRules.decide(match, prior, 60_000, window)
        assertEquals(LocalResult.DUPLICATE_TAP, again.result)
        assertEquals(null, again.kind)
        assertEquals(setOf("s1"), TapRules.onBus(prior + PriorTap("s1", null, LocalResult.DUPLICATE_TAP, 60_000)))
    }

    @Test
    fun `no consent, unknown card and other route`() {
        assertEquals(LocalResult.NO_CONSENT, TapRules.decide(CardMatch.OnRoute("s2", false), emptyList(), 0, window).result)
        assertEquals(TapDecision(LocalResult.UNKNOWN_CARD, null, null), TapRules.decide(CardMatch.Unknown, emptyList(), 0, window))
        val other = TapRules.decide(CardMatch.OtherRoute("s3"), emptyList(), 0, window)
        assertEquals(TapDecision(LocalResult.WRONG_ROUTE, "s3", TapKind.BOARD), other)
    }

    @Test
    fun `on bus and dropped off come from each rider's last counted tap`() {
        val prior = listOf(
            PriorTap("a", TapKind.BOARD, LocalResult.OK, 1),
            PriorTap("b", TapKind.BOARD, LocalResult.OK, 2),
            PriorTap("b", TapKind.ALIGHT, LocalResult.OK, 3),
            PriorTap("c", null, LocalResult.NO_CONSENT, 4),
            PriorTap("d", TapKind.BOARD, LocalResult.WRONG_ROUTE, 5),
        )
        assertEquals(setOf("a", "d"), TapRules.onBus(prior))
        assertEquals(setOf("b"), TapRules.droppedOff(prior))
        assertEquals(TapKind.ALIGHT, TapRules.manual("a", prior).kind)
    }

    @Test
    fun `direction follows the time of day`() {
        assertEquals("am", TapRules.directionFor(LocalTime.of(6, 30)))
        assertEquals("pm", TapRules.directionFor(LocalTime.of(15, 0)))
    }

    @Test
    fun `movement lock needs 5 s over 8 km per h and 10 s under to release`() {
        val lock = MovementLock()
        assertFalse(lock.update(3.0, 0))
        assertFalse(lock.update(3.0, 4_000))
        assertTrue(lock.update(3.0, 5_000))
        assertTrue(lock.update(0.5, 6_000))
        assertTrue(lock.update(0.5, 15_000))
        assertFalse(lock.update(0.5, 16_000))
        assertFalse(lock.update(null, 30_000))
    }
}
