package com.eelam.tototwende.core.model

/**
 * One card detected by the reader (notes §07.2.4). [readMillis] runs from the moment
 * Android hands the tag to the app until the data exchange finished or failed.
 * Android's own detection time before that is not measurable from the app.
 */
data class NfcTagRead(
    val atEpochMillis: Long,
    /** Lowercase hex, no separators, as read from Tag.getId(). */
    val uidHex: String,
    /** Short technology names, e.g. NfcA, MifareUltralight, IsoDep. */
    val techs: List<String>,
    /** NFC-A SAK byte, or null for non-NFC-A cards. */
    val sak: Int?,
    val atqaHex: String?,
    val readMillis: Double,
    val success: Boolean,
    /** Exception class when the exchange failed (card pulled away early, etc.). */
    val error: String?,
) {
    /**
     * A 4-byte UID starting 0x08 is randomly generated on every tap (ISO 14443-3).
     * Such cards cannot identify a child and must not be issued.
     */
    val randomUid: Boolean
        get() = uidHex.length == 8 && uidHex.startsWith("08")
}

/** One attempt in an NFC read test: either the reader saw the card, or the tester saw it miss. */
sealed interface NfcAttempt {
    val atEpochMillis: Long

    data class Read(val read: NfcTagRead) : NfcAttempt {
        override val atEpochMillis: Long get() = read.atEpochMillis
    }

    /** The tester tapped a card and nothing happened (pressed "Missed tap"). */
    data class Missed(override val atEpochMillis: Long) : NfcAttempt
}

/**
 * NFC read reliability test (notes §11.3): 200 taps per candidate card type,
 * pass if first-tap success >= 99% and read time < 500 ms.
 */
data class NfcTestConfig(
    val targetTaps: Int = 200,
    val minSuccessRate: Double = 0.99,
    val maxReadMillis: Double = 500.0,
    /** Same-card reads closer than this would be debounced on a trip (notes §07.2.4). */
    val rapidRepeatMillis: Long = 3_000,
)

enum class NfcTestResult { PASS, FAIL }

enum class NfcTestFailReason {
    INCOMPLETE,
    SUCCESS_RATE_BELOW_TARGET,
    READ_TIME_P95_ABOVE_TARGET,
    RANDOM_UID_CARD,
}

data class NfcReadSummary(
    val attempts: Int,
    val successfulReads: Int,
    val failedReads: Int,
    val missed: Int,
    /** successfulReads / attempts; null before the first attempt. */
    val successRate: Double?,
    val uniqueCards: Int,
    val readP50Millis: Double?,
    val readP95Millis: Double?,
    val readMaxMillis: Double?,
    /** Successful reads of the same card within [NfcTestConfig.rapidRepeatMillis]. */
    val rapidRepeats: Int,
    val randomUidCards: Int,
    val result: NfcTestResult,
    val failReasons: List<NfcTestFailReason>,
)

object NfcReadStats {

    fun summarize(attempts: List<NfcAttempt>, config: NfcTestConfig = NfcTestConfig()): NfcReadSummary {
        val reads = attempts.filterIsInstance<NfcAttempt.Read>().map { it.read }
        val ok = reads.filter { it.success }
        val failed = reads.size - ok.size
        val missed = attempts.count { it is NfcAttempt.Missed }
        val readTimes = ok.map { it.readMillis }
        val p95 = Stats.percentile(readTimes, 95.0)
        val successRate = if (attempts.isEmpty()) null else ok.size.toDouble() / attempts.size
        val randomUidCards = reads.filter { it.randomUid }.map { it.uidHex }.toSet().size

        val reasons = buildList {
            if (attempts.size < config.targetTaps) add(NfcTestFailReason.INCOMPLETE)
            if (successRate == null || successRate < config.minSuccessRate) {
                add(NfcTestFailReason.SUCCESS_RATE_BELOW_TARGET)
            }
            if (p95 == null || p95 >= config.maxReadMillis) add(NfcTestFailReason.READ_TIME_P95_ABOVE_TARGET)
            if (randomUidCards > 0) add(NfcTestFailReason.RANDOM_UID_CARD)
        }

        return NfcReadSummary(
            attempts = attempts.size,
            successfulReads = ok.size,
            failedReads = failed,
            missed = missed,
            successRate = successRate,
            uniqueCards = reads.map { it.uidHex }.toSet().size,
            readP50Millis = Stats.percentile(readTimes, 50.0),
            readP95Millis = p95,
            readMaxMillis = readTimes.maxOrNull(),
            rapidRepeats = rapidRepeats(ok, config.rapidRepeatMillis),
            randomUidCards = randomUidCards,
            result = if (reasons.isEmpty()) NfcTestResult.PASS else NfcTestResult.FAIL,
            failReasons = reasons,
        )
    }

    private fun rapidRepeats(reads: List<NfcTagRead>, windowMillis: Long): Int {
        val lastSeen = mutableMapOf<String, Long>()
        var count = 0
        reads.sortedBy { it.atEpochMillis }.forEach { read ->
            val previous = lastSeen[read.uidHex]
            if (previous != null && read.atEpochMillis - previous < windowMillis) count++
            lastSeen[read.uidHex] = read.atEpochMillis
        }
        return count
    }
}
