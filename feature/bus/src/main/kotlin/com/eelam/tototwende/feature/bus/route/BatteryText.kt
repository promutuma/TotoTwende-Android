package com.eelam.tototwende.feature.bus.route

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.model.BatteryDrainSummary
import com.eelam.tototwende.core.model.BatteryNotJudgedReason
import com.eelam.tototwende.core.model.BatteryVerdict
import com.eelam.tototwende.feature.bus.R

/** One sentence for the battery field test (notes §11.3), and its colour. */
@Composable
internal fun batteryVerdict(b: BatteryDrainSummary): Pair<String, StatusLevel> = when (b.verdict) {
    BatteryVerdict.PASS -> stringResource(R.string.battery_pass) to StatusLevel.OK
    BatteryVerdict.FAIL -> stringResource(R.string.battery_fail) to StatusLevel.BAD
    BatteryVerdict.NOT_JUDGED -> stringResource(
        when (b.notJudgedReason) {
            BatteryNotJudgedReason.CHARGING -> R.string.battery_not_judged_charging
            BatteryNotJudgedReason.TOO_SHORT -> R.string.battery_not_judged_short
            BatteryNotJudgedReason.UNKNOWN_LEVEL, null -> R.string.battery_not_judged_unknown
        },
    ) to StatusLevel.UNKNOWN
}

@Composable
internal fun batteryUsed(b: BatteryDrainSummary): String =
    if (b.startPct != null && b.endPct != null) {
        stringResource(R.string.battery_used_value, b.startPct!!, b.endPct!!)
    } else {
        stringResource(R.string.value_missing)
    }
