package com.eelam.tototwende.feature.bus.trip

import java.time.LocalTime
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/*
 * Pure trip logic (unit tested): card UID hashing, the tablet's tap decision, manifest
 * counts and the movement lock. The server is authoritative for every tap result; these
 * rules decide only what the handler sees right away, offline included.
 */

/** `uid_hash = hex(HMAC-SHA256(uid_hash_key, uppercase hex UID))` (DeviceConfig.uid_hash_key). */
object UidHasher {
    fun hash(key: String, uidHex: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(uidHex.trim().uppercase().toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}

/** What the tablet shows for a tap (Tap.local_result). */
enum class LocalResult(val wire: String) {
    OK("ok"),
    UNKNOWN_CARD("unknown_card"),
    CARD_INACTIVE("card_inactive"),
    WRONG_ROUTE("wrong_route"),
    NO_CONSENT("no_consent"),
    DUPLICATE_TAP("duplicate_tap"),
    ;

    companion object {
        fun of(wire: String?) = entries.firstOrNull { it.wire == wire }
    }
}

enum class TapKind(val wire: String) {
    BOARD("board"),
    ALIGHT("alight"),
    ;

    companion object {
        fun of(wire: String?) = entries.firstOrNull { it.wire == wire }
    }
}

/** Where a card was found in the cached rosters. */
sealed interface CardMatch {
    /** One of this route's riders. [trackable] is false without consent (N4). */
    data class OnRoute(val studentId: String, val trackable: Boolean) : CardMatch

    /** A rider of another route this tablet knows. */
    data class OtherRoute(val studentId: String) : CardMatch

    /** Not in any cached roster: unknown, or a card reported lost (not in the roster). */
    data object Unknown : CardMatch
}

/** A tap already recorded on this trip. */
data class PriorTap(val studentId: String?, val kind: TapKind?, val result: LocalResult, val atMillis: Long)

data class TapDecision(val result: LocalResult, val studentId: String?, val kind: TapKind?)

object TapRules {
    /** Same card again within this time is ignored entirely (UX debounce, notes 07 §2.4). */
    const val DEBOUNCE_MS = 3_000L

    /**
     * Decides one tap. A rider's next kind alternates: board, then alight, then board
     * again. A second ok tap within [duplicateWindowMs] is a duplicate (silent toast);
     * the server applies the same rule.
     */
    fun decide(match: CardMatch, prior: List<PriorTap>, nowMillis: Long, duplicateWindowMs: Long): TapDecision = when (match) {
        CardMatch.Unknown -> TapDecision(LocalResult.UNKNOWN_CARD, null, null)
        is CardMatch.OtherRoute -> TapDecision(LocalResult.WRONG_ROUTE, match.studentId, nextKind(match.studentId, prior))
        is CardMatch.OnRoute -> when {
            !match.trackable -> TapDecision(LocalResult.NO_CONSENT, match.studentId, null)
            else -> {
                val last = lastCounted(match.studentId, prior)
                if (last != null && nowMillis - last.atMillis in 0 until duplicateWindowMs) {
                    TapDecision(LocalResult.DUPLICATE_TAP, match.studentId, null)
                } else {
                    TapDecision(LocalResult.OK, match.studentId, nextKind(match.studentId, prior))
                }
            }
        }
    }

    /** A manual mark (forgotten card) for a rider: the next kind for them. */
    fun manual(studentId: String, prior: List<PriorTap>): TapDecision =
        TapDecision(LocalResult.OK, studentId, nextKind(studentId, prior))

    /** Board unless the rider's last counted tap was a board. */
    fun nextKind(studentId: String, prior: List<PriorTap>): TapKind =
        if (lastCounted(studentId, prior)?.kind == TapKind.BOARD) TapKind.ALIGHT else TapKind.BOARD

    /** Ok and wrong-route taps move a rider on or off the bus; the others don't. */
    private fun lastCounted(studentId: String, prior: List<PriorTap>): PriorTap? = prior
        .filter { it.studentId == studentId && it.kind != null && (it.result == LocalResult.OK || it.result == LocalResult.WRONG_ROUTE) }
        .maxByOrNull { it.atMillis }

    /** Riders whose last counted tap is a board: still on the bus. */
    fun onBus(prior: List<PriorTap>): Set<String> = riderStates(prior).filterValues { it == TapKind.BOARD }.keys

    fun droppedOff(prior: List<PriorTap>): Set<String> = riderStates(prior).filterValues { it == TapKind.ALIGHT }.keys

    private fun riderStates(prior: List<PriorTap>): Map<String, TapKind> = prior
        .filter { it.studentId != null && it.kind != null && (it.result == LocalResult.OK || it.result == LocalResult.WRONG_ROUTE) }
        .groupBy { it.studentId!! }
        .mapValues { (_, taps) -> taps.maxBy { it.atMillis }.kind!! }

    /** Morning before noon, afternoon after (schedules are not on the tablet yet). */
    fun directionFor(time: LocalTime): String = if (time.hour < 12) "am" else "pm"
}

/**
 * Movement lock (N8, notes 07 §2.3): over 8 km/h for 5 s locks manifest edits, manual
 * marks, End trip, field tools and settings. Taps and Emergency always work. It unlocks
 * after 10 s below the limit, so a bus crawling in traffic does not flicker.
 */
class MovementLock(
    private val limitMps: Double = 8.0 / 3.6,
    private val lockAfterMs: Long = 5_000,
    private val unlockAfterMs: Long = 10_000,
) {
    var locked = false
        private set
    private var fastSince: Long? = null
    private var slowSince: Long? = null

    /** Feeds one fix; returns whether the lock is on. A fix without speed counts as slow. */
    fun update(speedMps: Double?, atMillis: Long): Boolean {
        val fast = (speedMps ?: 0.0) > limitMps
        if (fast) {
            slowSince = null
            val since = fastSince ?: atMillis.also { fastSince = it }
            if (atMillis - since >= lockAfterMs) locked = true
        } else {
            fastSince = null
            val since = slowSince ?: atMillis.also { slowSince = it }
            if (atMillis - since >= unlockAfterMs) locked = false
        }
        return locked
    }
}
