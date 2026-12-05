package com.eelam.tototwende.core.model

/**
 * Battery field test (notes §11.3): "Full AM run with screen on, unplugged: > 40%
 * remaining after 2 h, or require a bus charger." Judged from a route recording: the
 * drain rate over the ride is projected over [projectHours] from a full battery.
 */
data class BatteryTestConfig(
    val projectHours: Double = 2.0,
    val minRemainingPct: Double = 40.0,
    /** Shorter rides give too coarse a rate (battery level moves in 1% steps). */
    val minDurationMillis: Long = 30 * 60 * 1_000L,
)

enum class BatteryVerdict { PASS, FAIL, NOT_JUDGED }

enum class BatteryNotJudgedReason { UNKNOWN_LEVEL, CHARGING, TOO_SHORT }

data class BatteryDrainSummary(
    val startPct: Int?,
    val endPct: Int?,
    val durationMillis: Long,
    val usedPct: Int?,
    val pctPerHour: Double?,
    /** Battery left after [BatteryTestConfig.projectHours] starting from 100%. */
    val projectedRemainingPct: Double?,
    val verdict: BatteryVerdict,
    val notJudgedReason: BatteryNotJudgedReason?,
)

object BatteryDrain {

    fun summarize(
        startPct: Int?,
        endPct: Int?,
        durationMillis: Long,
        chargingSeen: Boolean,
        config: BatteryTestConfig = BatteryTestConfig(),
    ): BatteryDrainSummary {
        val hours = durationMillis / 3_600_000.0
        val used = if (startPct != null && endPct != null) startPct - endPct else null
        val rate = if (used != null && hours > 0) used.coerceAtLeast(0) / hours else null
        val projected = rate?.let { (100.0 - it * config.projectHours).coerceAtLeast(0.0) }

        val reason = when {
            used == null || rate == null -> BatteryNotJudgedReason.UNKNOWN_LEVEL
            chargingSeen -> BatteryNotJudgedReason.CHARGING
            durationMillis < config.minDurationMillis -> BatteryNotJudgedReason.TOO_SHORT
            else -> null
        }
        val verdict = when {
            reason != null -> BatteryVerdict.NOT_JUDGED
            projected!! > config.minRemainingPct -> BatteryVerdict.PASS
            else -> BatteryVerdict.FAIL
        }
        return BatteryDrainSummary(
            startPct = startPct,
            endPct = endPct,
            durationMillis = durationMillis,
            usedPct = used,
            pctPerHour = rate,
            projectedRemainingPct = projected,
            verdict = verdict,
            notJudgedReason = reason,
        )
    }
}
