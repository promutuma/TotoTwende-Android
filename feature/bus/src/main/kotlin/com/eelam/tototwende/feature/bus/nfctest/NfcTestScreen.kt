package com.eelam.tototwende.feature.bus.nfctest

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.eelam.tototwende.core.designsystem.BigStatusIcon
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.CheckItem
import com.eelam.tototwende.core.designsystem.ChoiceTile
import com.eelam.tototwende.core.designsystem.CountTile
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KeyValueRow
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.Panel
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.core.designsystem.PillTone
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatPill
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.designsystem.VerdictTextStyle
import com.eelam.tototwende.core.designsystem.textColor
import com.eelam.tototwende.core.model.NfcAttempt
import com.eelam.tototwende.core.model.NfcReadSummary
import com.eelam.tototwende.core.model.NfcTestFailReason
import com.eelam.tototwende.core.model.NfcTestResult
import com.eelam.tototwende.core.nfc.NfcState
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.FillScrollColumn
import com.eelam.tototwende.feature.bus.ui.KeepScreenOn
import com.eelam.tototwende.feature.bus.ui.TwoPaneMinWidth
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import com.eelam.tototwende.feature.bus.ui.rememberTapFeedback
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.eelam.tototwende.core.designsystem.R as DsR

private val clock = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Africa/Nairobi"))

/**
 * NFC read test (notes §07.2.4, §11.3). There is no mockup for it; it borrows the tap
 * screen of mockups T6 to T10 (dashed tap zone, green good tap, red problem tap) and the
 * panels of the other field tools.
 */
@Composable
fun NfcTestScreen(
    onBack: () -> Unit,
    viewModel: NfcTestViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val nfcState by viewModel.nfcState.collectAsStateWithLifecycle()
    val running = state is NfcTestUiState.Running

    // Leaving mid-session would lose the taps: back discards only on purpose (Discard button).
    BackHandler(enabled = running) { }

    val title = when (val s = state) {
        is NfcTestUiState.Setup -> stringResource(R.string.nfc_test_title)
        is NfcTestUiState.Running -> stringResource(R.string.nfc_test_title_card, s.cardLabel)
        is NfcTestUiState.Finished -> stringResource(R.string.nfc_test_title_card, s.cardLabel)
    }

    KioskScaffold(
        topBar = {
            BusTopBar(title = title, onBack = if (running) null else onBack) {
                when (nfcState) {
                    NfcState.ON -> StatPill(stringResource(R.string.pill_nfc_on), DsR.drawable.ms_nfc, tone = PillTone.OK)
                    NfcState.OFF -> StatPill(stringResource(R.string.pill_nfc_off), DsR.drawable.ms_nfc, tone = PillTone.BAD)
                    NfcState.NOT_PRESENT -> StatPill(stringResource(R.string.pill_nfc_none), DsR.drawable.ms_nfc, tone = PillTone.BAD)
                }
            }
        },
    ) {
        when (val s = state) {
            is NfcTestUiState.Setup -> SetupContent(
                state = s,
                nfcState = nfcState,
                targetTaps = viewModel.targetTaps,
                onFormChange = viewModel::updateForm,
                onStart = viewModel::start,
                modifier = Modifier.weight(1f),
            )
            is NfcTestUiState.Running -> RunningContent(
                state = s,
                nfcState = nfcState,
                viewModel = viewModel,
                modifier = Modifier.weight(1f),
            )
            is NfcTestUiState.Finished -> FinishedContent(
                state = s,
                onNewSession = viewModel::newSession,
                onDone = onBack,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NfcOffWarning(nfcState: NfcState) {
    if (nfcState == NfcState.ON) return
    val context = LocalContext.current
    CheckItem(
        StatusLevel.BAD,
        stringResource(if (nfcState == NfcState.OFF) R.string.problem_nfc_off_title else R.string.problem_no_nfc_title),
        body = stringResource(if (nfcState == NfcState.OFF) R.string.nfc_off else R.string.nfc_not_present),
    ) {
        if (nfcState == NfcState.OFF) {
            KioskButton(
                stringResource(R.string.open_nfc_settings),
                { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) },
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = DsR.drawable.ms_nfc,
                style = KioskButtonStyle.WHITE,
            )
        }
    }
}

// ---- Setup ----------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupContent(
    state: NfcTestUiState.Setup,
    nfcState: NfcState,
    targetTaps: Int,
    onFormChange: ((NfcTestForm) -> NfcTestForm) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = state.form
    TwoPanes(
        modifier = modifier,
        rightWidth = 420.dp,
        left = {
            PanelLabel(stringResource(R.string.label_card_type))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CARD_PRESETS.forEach { preset ->
                    ChoiceTile(
                        text = preset,
                        selected = form.cardLabel == preset,
                        onClick = { onFormChange { it.copy(cardLabel = preset) } },
                        modifier = Modifier.width(170.dp),
                    )
                }
            }
            OutlinedTextField(
                value = form.cardLabel,
                onValueChange = { v -> onFormChange { it.copy(cardLabel = v) } },
                label = { Text(stringResource(R.string.label_card_type)) },
                isError = state.errors.cardLabel != null,
                supportingText = state.errors.cardLabel?.let { { Text(stringResource(it)) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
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
            OutlinedTextField(
                value = form.conditions,
                onValueChange = { v -> onFormChange { it.copy(conditions = v) } },
                label = { Text(stringResource(R.string.label_conditions)) },
                placeholder = { Text(stringResource(R.string.conditions_placeholder)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        right = {
            KioskIcon(DsR.drawable.ms_contactless, size = 40.dp, tint = BrandColors.Blue)
            Text(stringResource(R.string.nfc_setup_heading), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp)
            Text(pluralStringResource(R.plurals.nfc_test_intro, targetTaps, targetTaps), fontSize = 16.sp, color = KioskTokens.Muted)
            NfcOffWarning(nfcState)
            Grow()
            KioskButton(
                stringResource(R.string.start_session),
                onStart,
                Modifier.fillMaxWidth(),
                icon = DsR.drawable.ms_play_arrow,
                style = KioskButtonStyle.GO,
                big = true,
                enabled = nfcState == NfcState.ON,
            )
        },
    )
}

// ---- Running --------------------------------------------------------------------------

@Composable
private fun RunningContent(
    state: NfcTestUiState.Running,
    nfcState: NfcState,
    viewModel: NfcTestViewModel,
    modifier: Modifier = Modifier,
) {
    KeepScreenOn()
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    if (activity != null) {
        LaunchedEffect(activity, lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.collectReads(activity)
            }
        }
    }

    val feedback = rememberTapFeedback()
    LaunchedEffect(state.signalSeq) {
        when (state.signal) {
            TapSignal.OK -> feedback.success()
            TapSignal.FAILED, TapSignal.RANDOM_UID -> feedback.failure()
            TapSignal.MISSED, null -> Unit
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= TwoPaneMinWidth) {
            Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NfcOffWarning(nfcState)
                    TapZone(state, Modifier.fillMaxWidth().weight(1f))
                }
                FillScrollColumn(Modifier.width(340.dp).fillMaxHeight()) { RunningSide(state, viewModel) }
            }
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NfcOffWarning(nfcState)
                TapZone(state, Modifier.fillMaxWidth().height(300.dp))
                RunningSide(state, viewModel)
            }
        }
    }
}

@Composable
private fun ColumnScope.RunningSide(state: NfcTestUiState.Running, viewModel: NfcTestViewModel) {
    val summary = state.summary
    Panel(Modifier.fillMaxWidth(), padding = 14.dp, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.taps_done), fontSize = 13.sp, color = KioskTokens.Muted)
        Text(
            stringResource(R.string.taps_progress, summary.attempts, state.targetTaps),
            fontFamily = Poppins,
            fontWeight = FontWeight.Bold,
            fontSize = 34.sp,
        )
        LinearProgressIndicator(
            progress = { (summary.attempts.toFloat() / state.targetTaps).coerceAtMost(1f) },
            color = BrandColors.Mint,
            trackColor = Color(0x29FFFFFF),
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CountTile(percent(summary.successRate), stringResource(R.string.metric_first_tap_success), DsR.drawable.ms_check_circle, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CountTile(millis(summary.readP95Millis), stringResource(R.string.metric_read_p95), DsR.drawable.ms_timer, Modifier.weight(1f))
        CountTile(summary.missed.toString(), stringResource(R.string.metric_missed), DsR.drawable.ms_do_not_disturb_on, Modifier.weight(1f))
    }
    RecentAttempts(state.recent)
    Grow()
    KioskButton(
        stringResource(R.string.missed_tap),
        viewModel::markMissed,
        Modifier.fillMaxWidth(),
        icon = DsR.drawable.ms_touch_app,
        style = KioskButtonStyle.YELLOW,
    )
    if (summary.missed > 0) {
        KioskButton(stringResource(R.string.undo_missed), viewModel::undoMissed, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_undo)
    }
    KioskButton(
        stringResource(R.string.finish_session),
        viewModel::finish,
        Modifier.fillMaxWidth(),
        icon = DsR.drawable.ms_save,
        style = KioskButtonStyle.GO,
    )
    KioskButton(stringResource(R.string.discard_session), viewModel::cancel, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_delete)
}

/**
 * The tap zone (.tap): dashed outline and a yellow contactless icon while waiting; filled
 * green, red or amber for the latest attempt, with its icon and words.
 */
@Composable
private fun TapZone(state: NfcTestUiState.Running, modifier: Modifier = Modifier) {
    val last = state.recent.firstOrNull()
    val (background, content, icon, text) = when (state.signal) {
        null -> TapLook(Color.Transparent, Color.White, DsR.drawable.ms_contactless, stringResource(R.string.tap_card_now))
        TapSignal.OK -> TapLook(
            BrandColors.TwendeGreen,
            Color.White,
            DsR.drawable.ms_check_circle,
            stringResource(R.string.tap_ok, (last as? NfcAttempt.Read)?.read?.readMillis ?: 0.0),
        )
        TapSignal.FAILED -> TapLook(
            BrandColors.Error,
            Color.White,
            DsR.drawable.ms_cancel,
            stringResource(R.string.tap_failed, (last as? NfcAttempt.Read)?.read?.error.orEmpty()),
        )
        TapSignal.RANDOM_UID -> TapLook(BrandColors.Error, Color.White, DsR.drawable.ms_error, stringResource(R.string.tap_random_uid))
        TapSignal.MISSED -> TapLook(BrandColors.Amber, BrandColors.NightNavy, DsR.drawable.ms_do_not_disturb_on, stringResource(R.string.tap_missed_recorded))
    }
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier
            .clip(shape)
            .background(background)
            .then(
                if (state.signal == null) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            Color(0x59FFFFFF),
                            cornerRadius = CornerRadius(28.dp.toPx()),
                            style = Stroke(4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 16f))),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(150.dp)
                .clip(CircleShape)
                .background(if (state.signal == null) Color(0x1AFFFFFF) else Color(0x24000000)),
            contentAlignment = Alignment.Center,
        ) {
            KioskIcon(icon, size = 96.dp, tint = if (state.signal == null) BrandColors.BusYellow else content)
        }
        Text(
            text,
            color = content,
            fontFamily = Poppins,
            fontWeight = FontWeight.Bold,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            textAlign = TextAlign.Center,
        )
        if (state.signal == null) {
            Text(stringResource(R.string.tap_card_now_sw), color = KioskTokens.Muted, fontSize = 20.sp, textAlign = TextAlign.Center)
        }
    }
}

private data class TapLook(val background: Color, val content: Color, val icon: Int, val text: String)

@Composable
private fun RecentAttempts(recent: List<NfcAttempt>) {
    if (recent.isEmpty()) return
    Panel(Modifier.fillMaxWidth(), padding = 14.dp, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.recent_attempts), fontSize = 13.sp, color = KioskTokens.Muted)
        recent.forEach { attempt ->
            val time = clock.format(Instant.ofEpochMilli(attempt.atEpochMillis))
            val (line, level) = when (attempt) {
                is NfcAttempt.Missed -> "$time  ${stringResource(R.string.attempt_missed)}" to StatusLevel.WARN
                is NfcAttempt.Read -> {
                    val r = attempt.read
                    val outcome = if (r.success) millis(r.readMillis) else (r.error ?: "?")
                    "$time  ${r.uidHex}  $outcome" to if (r.success) StatusLevel.OK else StatusLevel.BAD
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                KioskIcon(level.icon, size = 16.dp, tint = level.textColor())
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = if (level == StatusLevel.OK) Color.White else level.textColor())
            }
        }
    }
}

// ---- Finished -------------------------------------------------------------------------

@Composable
private fun FinishedContent(
    state: NfcTestUiState.Finished,
    onNewSession: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = state.summary
    val passed = summary.result == NfcTestResult.PASS
    TwoPanes(
        modifier = modifier,
        rightWidth = 380.dp,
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
                        stringResource(R.string.nfc_target, state.config.targetTaps, state.config.minSuccessRate * 100, state.config.maxReadMillis),
                        fontSize = 15.sp,
                        color = KioskTokens.Muted,
                    )
                }
            }
            SummaryRows(summary)
        },
        right = {
            PanelLabel(stringResource(R.string.nfc_findings))
            if (summary.failReasons.isEmpty()) {
                CheckItem(StatusLevel.OK, stringResource(R.string.nfc_all_targets_met))
            }
            summary.failReasons.forEach { reason ->
                CheckItem(
                    StatusLevel.BAD,
                    when (reason) {
                        NfcTestFailReason.INCOMPLETE -> stringResource(R.string.reason_incomplete, summary.attempts, state.config.targetTaps)
                        NfcTestFailReason.SUCCESS_RATE_BELOW_TARGET -> stringResource(R.string.reason_success_rate)
                        NfcTestFailReason.READ_TIME_P95_ABOVE_TARGET -> stringResource(R.string.reason_read_time)
                        NfcTestFailReason.RANDOM_UID_CARD -> stringResource(R.string.reason_random_uid)
                    },
                )
            }
            InlineNote(
                stringResource(if (state.saved) R.string.saved_note else R.string.save_failed),
                if (state.saved) null else StatusLevel.BAD,
                icon = if (state.saved) DsR.drawable.ms_save else DsR.drawable.ms_error,
            )
            Grow()
            KioskButton(stringResource(R.string.new_session), onNewSession, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_contactless)
            KioskButton(
                stringResource(R.string.back_to_tools),
                onDone,
                Modifier.fillMaxWidth(),
                icon = DsR.drawable.ms_arrow_back,
                style = KioskButtonStyle.GO,
            )
        },
    )
}

@Composable
private fun SummaryRows(summary: NfcReadSummary) {
    Column(Modifier.fillMaxWidth().heightIn(min = 0.dp)) {
        KeyValueRow(stringResource(R.string.metric_attempts), summary.attempts.toString())
        KeyValueRow(stringResource(R.string.metric_first_tap_success), percent(summary.successRate))
        KeyValueRow(stringResource(R.string.metric_read_failed), summary.failedReads.toString())
        KeyValueRow(stringResource(R.string.metric_missed), summary.missed.toString())
        KeyValueRow(stringResource(R.string.metric_read_p50), millis(summary.readP50Millis))
        KeyValueRow(stringResource(R.string.metric_read_p95), millis(summary.readP95Millis))
        KeyValueRow(stringResource(R.string.metric_read_max), millis(summary.readMaxMillis))
        KeyValueRow(stringResource(R.string.metric_unique_cards), summary.uniqueCards.toString())
        KeyValueRow(stringResource(R.string.metric_rapid_repeats), summary.rapidRepeats.toString(), divider = false)
    }
}

@Composable
internal fun percent(rate: Double?): String =
    if (rate == null) stringResource(R.string.value_missing) else stringResource(R.string.percent_value, rate * 100)

@Composable
internal fun millis(value: Double?): String =
    if (value == null) stringResource(R.string.value_missing) else stringResource(R.string.ms_value, value)

/** Candidate card classes (notes §13 Q16). Labels are product names, not translated. */
private val CARD_PRESETS = listOf("NTAG213", "NTAG215", "MIFARE Classic 1K", "MIFARE Ultralight", "NTAG 424 DNA")
