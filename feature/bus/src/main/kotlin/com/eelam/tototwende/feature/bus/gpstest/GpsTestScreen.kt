package com.eelam.tototwende.feature.bus.gpstest

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.SyncStatus
import com.eelam.tototwende.core.designsystem.BigNumberStyle
import com.eelam.tototwende.core.designsystem.BigStatusIcon
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.CheckItem
import com.eelam.tototwende.core.designsystem.ChoiceTile
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.MetricCell
import com.eelam.tototwende.core.designsystem.MetricTable
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.core.designsystem.PillTone
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.ProgressRing
import com.eelam.tototwende.core.designsystem.StatPill
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.designsystem.VerdictTextStyle
import com.eelam.tototwende.core.designsystem.textColor
import com.eelam.tototwende.core.model.GpsAccuracySummary
import com.eelam.tototwende.core.model.GpsTestConfig
import com.eelam.tototwende.core.model.GpsTestFailReason
import com.eelam.tototwende.core.model.GpsTestResult
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.KeepScreenOn
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import com.eelam.tototwende.core.designsystem.R as DsR

@Composable
fun GpsTestScreen(
    onBack: () -> Unit,
    viewModel: GpsTestViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val todayTests by viewModel.todayTests.collectAsStateWithLifecycle()
    val running = state is GpsTestUiState.Running

    BackHandler(enabled = running) { viewModel.cancel() }

    val title = when (val s = state) {
        is GpsTestUiState.Setup -> stringResource(R.string.gps_test_title)
        is GpsTestUiState.Running -> stringResource(R.string.gps_test_title_at, s.locationLabel)
        is GpsTestUiState.Finished -> stringResource(R.string.gps_test_title_at, s.locationLabel)
    }

    KioskScaffold(
        topBar = {
            BusTopBar(title = title, onBack = if (running) viewModel::cancel else onBack) {
                when (val s = state) {
                    is GpsTestUiState.Running -> StatPill(
                        stringResource(if (s.hasReference) R.string.pill_reference_entered else R.string.pill_no_reference),
                        DsR.drawable.ms_location_on,
                    )
                    is GpsTestUiState.Finished -> UploadPill(todayTests.firstOrNull { it.clientEventId == s.savedId }, s.saved)
                    is GpsTestUiState.Setup -> Unit
                }
            }
        },
    ) {
        when (val s = state) {
            is GpsTestUiState.Setup -> SetupContent(
                state = s,
                durationSeconds = viewModel.durationSeconds,
                todayTests = todayTests,
                onFormChange = viewModel::updateForm,
                onStart = viewModel::start,
                modifier = Modifier.weight(1f),
            )
            is GpsTestUiState.Running -> RunningContent(s, onStop = viewModel::cancel, modifier = Modifier.weight(1f))
            is GpsTestUiState.Finished -> FinishedContent(
                state = s,
                todayTests = todayTests,
                onRepeat = viewModel::runAgain,
                onNextSpot = viewModel::nextSpot,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun UploadPill(test: GpsAccuracyTestEntity?, saved: Boolean) {
    when {
        !saved -> StatPill(stringResource(R.string.pill_not_saved), DsR.drawable.ms_error, tone = PillTone.BAD)
        test?.syncStatus == SyncStatus.SYNCED -> StatPill(stringResource(R.string.results_uploaded), DsR.drawable.ms_cloud_done, tone = PillTone.OK)
        test?.syncStatus == SyncStatus.REJECTED -> StatPill(stringResource(R.string.pill_rejected), DsR.drawable.ms_cloud_off, tone = PillTone.BAD)
        else -> StatPill(stringResource(R.string.pill_waiting_upload), DsR.drawable.ms_cloud_upload)
    }
}

// ---- Setup (no mockup: same panels and controls as T21) ---------------------------------

@Composable
private fun SetupContent(
    state: GpsTestUiState.Setup,
    durationSeconds: Int,
    todayTests: List<GpsAccuracyTestEntity>,
    onFormChange: ((GpsTestForm) -> GpsTestForm) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = state.form
    TwoPanes(
        modifier = modifier,
        rightWidth = 420.dp,
        left = {
            PanelLabel(stringResource(R.string.label_location))
            val presets = listOf(
                stringResource(R.string.preset_school_gate),
                stringResource(R.string.preset_open_stop),
                stringResource(R.string.preset_built_up_stop),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                presets.forEach { preset ->
                    ChoiceTile(
                        text = preset,
                        selected = form.locationLabel == preset,
                        onClick = { onFormChange { it.copy(locationLabel = preset) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            OutlinedTextField(
                value = form.locationLabel,
                onValueChange = { v -> onFormChange { it.copy(locationLabel = v) } },
                label = { Text(stringResource(R.string.label_spot_name)) },
                isError = state.errors.locationLabel != null,
                supportingText = state.errors.locationLabel?.let { { Text(stringResource(it)) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.testerName,
                onValueChange = { v -> onFormChange { it.copy(testerName = v) } },
                label = { Text(stringResource(R.string.label_tester)) },
                isError = state.errors.testerName != null,
                supportingText = state.errors.testerName?.let { { Text(stringResource(it)) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.label_reference_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.label_reference_help), fontSize = 15.sp, color = KioskTokens.Muted)
            val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = form.referenceLat,
                    onValueChange = { v -> onFormChange { it.copy(referenceLat = v) } },
                    label = { Text(stringResource(R.string.label_ref_lat)) },
                    placeholder = { Text("-1.292100") },
                    isError = state.errors.referenceLat != null,
                    supportingText = state.errors.referenceLat?.let { { Text(stringResource(it)) } },
                    singleLine = true,
                    keyboardOptions = decimal,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = form.referenceLng,
                    onValueChange = { v -> onFormChange { it.copy(referenceLng = v) } },
                    label = { Text(stringResource(R.string.label_ref_lng)) },
                    placeholder = { Text("36.821900") },
                    isError = state.errors.referenceLng != null,
                    supportingText = state.errors.referenceLng?.let { { Text(stringResource(it)) } },
                    singleLine = true,
                    keyboardOptions = decimal.copy(imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f),
                )
            }
        },
        right = {
            KioskIcon(DsR.drawable.ms_timer, size = 40.dp, tint = BrandColors.Mint)
            Text(stringResource(R.string.gps_setup_heading), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp)
            Text(
                pluralStringResource(R.plurals.gps_test_intro, durationSeconds, durationSeconds),
                fontSize = 16.sp,
                color = KioskTokens.Muted,
            )
            state.message?.let { InlineNote(stringResource(it), StatusLevel.BAD) }
            if (todayTests.isNotEmpty()) {
                PanelLabel(stringResource(R.string.gps_spots_today), Modifier.padding(top = 6.dp))
                todayTests.take(3).forEach { SpotRow(it) }
            }
            Grow()
            KioskButton(
                stringResource(R.string.start_test),
                onStart,
                Modifier.fillMaxWidth(),
                icon = DsR.drawable.ms_play_arrow,
                style = KioskButtonStyle.GO,
                big = true,
            )
        },
    )
}

// ---- T21: running ---------------------------------------------------------------------

@Composable
private fun RunningContent(state: GpsTestUiState.Running, onStop: () -> Unit, modifier: Modifier = Modifier) {
    KeepScreenOn()
    val remainingSeconds = ((state.durationMillis - state.elapsedMillis + 999) / 1_000).toInt()
    val totalSeconds = (state.durationMillis / 1_000).toInt()
    val summary = state.summary
    TwoPanes(
        modifier = modifier,
        rightWidth = 340.dp,
        // Mockup T21 puts the countdown on the left; here it is the fixed right panel so the
        // live number and chart get the width.
        left = {
            PanelLabel(stringResource(R.string.accuracy_now))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val now = state.currentAccuracyM
                val level = when {
                    now == null -> StatusLevel.UNKNOWN
                    now < GPS_THRESHOLD_M -> StatusLevel.OK
                    else -> StatusLevel.WARN
                }
                Text(
                    if (now == null) stringResource(R.string.value_searching) else stringResource(R.string.gps_value_m, now),
                    style = BigNumberStyle,
                    color = if (now == null) Color.White else level.textColor(),
                )
                Text(stringResource(R.string.accuracy_now_hint), color = KioskTokens.Muted, modifier = Modifier.padding(bottom = 10.dp))
            }
            AccuracyChart(state.recentAccuracies, GPS_THRESHOLD_M)
            MetricTable(
                header = listOf(
                    pluralStringResource(R.plurals.so_far, totalSeconds, summary.samples, totalSeconds),
                    "p50",
                    "p95",
                    stringResource(R.string.col_max),
                ),
                rows = buildList {
                    add(
                        listOf(
                            MetricCell(stringResource(R.string.row_phone_accuracy)),
                            MetricCell(metres(summary.accuracyP50M)),
                            MetricCell(metres(summary.accuracyP95M)),
                            MetricCell(metres(summary.accuracyMaxM)),
                        ),
                    )
                    if (state.hasReference) {
                        add(
                            listOf(
                                MetricCell(stringResource(R.string.row_distance_reference)),
                                MetricCell(metres(summary.cep50M)),
                                MetricCell(metres(summary.cep95M)),
                                MetricCell(metres(summary.offsetMaxM)),
                            ),
                        )
                    }
                },
            )
        },
        right = {
            ProgressRing(
                progress = remainingSeconds.toFloat() / totalSeconds,
                size = 220.dp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    KioskIcon(DsR.drawable.ms_timer, size = 28.dp, tint = KioskTokens.Muted)
                    Text(stringResource(R.string.seconds_short, remainingSeconds), style = BigNumberStyle)
                    Text(stringResource(R.string.seconds_of_total, totalSeconds), fontSize = 15.sp, color = KioskTokens.Muted)
                }
            }
            Text(
                stringResource(R.string.running_title),
                fontFamily = Poppins,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.running_hint),
                fontSize = 15.sp,
                color = KioskTokens.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Grow()
            KioskButton(stringResource(R.string.cancel_test), onStop, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_stop_circle)
        },
    )
}

/** Live accuracy line with the dashed 5 m target line (mockup T21, Compose Canvas). */
@Composable
private fun AccuracyChart(values: List<Double>, thresholdM: Double) {
    val label = stringResource(R.string.chart_target_line, thresholdM)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x0DFFFFFF))
            .padding(8.dp),
    ) {
        Text(label, color = BrandColors.BusYellow, fontSize = 12.sp)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(130.dp),
        ) {
            // Scale: 0 m at the bottom, at least twice the target at the top.
            val top = maxOf(thresholdM * 2, (values.maxOrNull() ?: 0.0) * 1.1)
            fun y(v: Double) = (size.height * (1 - v / top)).toFloat()
            val lineY = y(thresholdM)
            drawLine(
                BrandColors.BusYellow,
                Offset(0f, lineY),
                Offset(size.width, lineY),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f)),
            )
            if (values.size >= 2) {
                val step = size.width / (CHART_SLOTS - 1)
                val path = Path()
                values.forEachIndexed { i, v ->
                    val x = i * step
                    if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
                }
                drawPath(path, BrandColors.Mint, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(BrandColors.Mint, 6.dp.toPx(), Offset((values.size - 1) * step, y(values.last())))
            }
        }
    }
}

// ---- T22: result ----------------------------------------------------------------------

@Composable
private fun FinishedContent(
    state: GpsTestUiState.Finished,
    todayTests: List<GpsAccuracyTestEntity>,
    onRepeat: () -> Unit,
    onNextSpot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = state.summary
    val passed = summary.result == GpsTestResult.PASS
    TwoPanes(
        modifier = modifier,
        rightWidth = 340.dp,
        left = {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                BigStatusIcon(
                    level = if (passed) StatusLevel.OK else StatusLevel.BAD,
                    icon = if (passed) DsR.drawable.ms_check_circle else DsR.drawable.ms_cancel,
                    size = 80.dp,
                )
                Column {
                    Text(stringResource(if (passed) R.string.verdict_pass else R.string.verdict_fail), style = VerdictTextStyle)
                    Text(
                        stringResource(if (passed) R.string.verdict_pass_body else R.string.verdict_fail_body, metres(state.thresholdM)),
                        fontSize = 16.sp,
                        color = KioskTokens.Muted,
                    )
                }
            }
            ResultTable(summary, state.hasReference, state.thresholdM)
            summary.failReasons.forEach { reason ->
                InlineNote(
                    stringResource(
                        when (reason) {
                            GpsTestFailReason.TOO_FEW_SAMPLES -> R.string.reason_too_few
                            GpsTestFailReason.ACCURACY_P95_ABOVE_THRESHOLD -> R.string.reason_p95
                            GpsTestFailReason.CEP95_ABOVE_THRESHOLD -> R.string.reason_cep95
                        },
                    ),
                    StatusLevel.BAD,
                )
            }
            Text(
                pluralStringResource(
                    if (state.hasReference) R.plurals.result_footer_reference else R.plurals.result_footer,
                    summary.samples,
                    summary.samples,
                    Build.MODEL,
                    Build.VERSION.RELEASE,
                ),
                fontSize = 15.sp,
                color = KioskTokens.Muted,
            )
            if (!state.saved) InlineNote(stringResource(R.string.save_failed), StatusLevel.BAD)
            Grow()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KioskButton(stringResource(R.string.repeat_here), onRepeat, Modifier.weight(1f), icon = DsR.drawable.ms_replay)
                KioskButton(
                    stringResource(R.string.next_spot),
                    onNextSpot,
                    Modifier.weight(1f),
                    trailingIcon = DsR.drawable.ms_arrow_forward,
                    style = KioskButtonStyle.GO,
                )
            }
        },
        right = {
            PanelLabel(stringResource(R.string.gps_spots_today))
            if (todayTests.isEmpty()) {
                Text(stringResource(R.string.results_empty), color = KioskTokens.Muted)
            }
            todayTests.forEach { SpotRow(it) }
            Grow()
            Text(stringResource(R.string.honest_note), fontSize = 13.sp, color = KioskTokens.Muted)
        },
    )
}

@Composable
private fun ResultTable(summary: GpsAccuracySummary, hasReference: Boolean, thresholdM: Double) {
    fun level(v: Double?) = if (v != null && v < thresholdM) null else StatusLevel.BAD
    MetricTable(
        header = listOf("", "p50", "p95", stringResource(R.string.col_max)),
        large = true,
        rows = buildList {
            add(
                listOf(
                    MetricCell(stringResource(R.string.row_phone_accuracy)),
                    MetricCell(metres(summary.accuracyP50M)),
                    MetricCell(metres(summary.accuracyP95M), level(summary.accuracyP95M)),
                    MetricCell(metres(summary.accuracyMaxM)),
                ),
            )
            if (hasReference) {
                add(
                    listOf(
                        MetricCell(stringResource(R.string.row_distance_reference)),
                        MetricCell(stringResource(R.string.cep50_value, metres(summary.cep50M))),
                        MetricCell(stringResource(R.string.cep95_value, metres(summary.cep95M)), level(summary.cep95M)),
                        MetricCell(metres(summary.offsetMaxM)),
                    ),
                )
            }
        },
    )
}

/** One spot in the "today" list (mockup T22 right panel). */
@Composable
private fun SpotRow(test: GpsAccuracyTestEntity) {
    val passed = test.result == "pass"
    val figures = buildString {
        append("p95 ")
        append(metres(test.accuracyP95M))
        if (test.referenceLat != null) {
            append(" · CEP95 ")
            append(metres(test.cep95M))
        }
    }
    CheckItem(
        level = if (passed) StatusLevel.OK else StatusLevel.BAD,
        title = test.locationLabel,
        body = figures,
    )
}

/** The pass line for the live view; the verdict uses the saved run's own threshold. */
private val GPS_THRESHOLD_M = GpsTestConfig().thresholdMeters
private const val CHART_SLOTS = 60

@Composable
internal fun metres(value: Double?): String =
    if (value == null) stringResource(R.string.value_missing) else stringResource(R.string.gps_value_m, value)
