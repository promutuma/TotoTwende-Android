package com.eelam.tototwende.feature.bus.cards

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.ChoiceTile
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatPill
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.network.CardIssueSession
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.trip.problemText
import com.eelam.tototwende.feature.bus.trip.timeText
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.KeepScreenOn
import com.eelam.tototwende.feature.bus.ui.PinDots
import com.eelam.tototwende.feature.bus.ui.PinPad
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import java.time.Instant
import com.eelam.tototwende.core.designsystem.R as DsR

/** Card issue mode, from the field tools: pick the office's session, claim it, tap cards. */
@Composable
fun CardIssueScreen(onBack: () -> Unit, viewModel: CardIssueViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val back = if (state.step == CardIssueStep.SESSIONS) onBack else viewModel::backToSessions
    KioskScaffold(
        topBar = {
            BusTopBar(stringResource(R.string.cards_title), onBack = back) {
                state.session?.let { StatPill(stringResource(R.string.cards_session_pill, it.code), DsR.drawable.ms_key) }
            }
        },
    ) {
        when {
            !state.enrolled -> NotEnrolled(onBack)
            state.step == CardIssueStep.SESSIONS -> Sessions(state, viewModel::refresh, viewModel::pick)
            state.step == CardIssueStep.CLAIM -> Claim(state, viewModel)
            else -> Reading(state, viewModel)
        }
    }
}

@Composable
private fun NotEnrolled(onBack: () -> Unit) {
    InlineNote(stringResource(R.string.cards_not_enrolled), StatusLevel.WARN)
    KioskButton(stringResource(R.string.nav_back), onBack, icon = DsR.drawable.ms_arrow_back)
}

@Composable
private fun ColumnScope.Sessions(state: CardIssueUiState, onRefresh: () -> Unit, onPick: (CardIssueSession) -> Unit) {
    TwoPanes(
        modifier = Modifier.weight(1f),
        left = {
            PanelLabel(stringResource(R.string.cards_sessions))
            when {
                state.loading && state.sessions.isEmpty() -> InlineNote(stringResource(R.string.cards_loading), null, icon = DsR.drawable.ms_hourglass_top)
                state.problem != null -> InlineNote(problemText(state.problem), StatusLevel.WARN)
                state.sessions.isEmpty() -> InlineNote(stringResource(R.string.cards_no_session), StatusLevel.WARN)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.sessions.forEach { s ->
                    ChoiceTile(
                        text = stringResource(R.string.cards_session_tile, s.code, untilText(s.expiresAt)),
                        selected = false,
                        onClick = { onPick(s) },
                        icon = DsR.drawable.ms_key,
                    )
                }
            }
            Grow()
            KioskButton(
                stringResource(if (state.loading) R.string.bus_home_refreshing else R.string.bus_home_refresh),
                onRefresh,
                Modifier.fillMaxWidth(),
                icon = DsR.drawable.ms_refresh,
                enabled = !state.loading,
            )
        },
        right = {
            PanelLabel(stringResource(R.string.cards_how_title))
            Text(stringResource(R.string.cards_how_body), fontSize = 17.sp, lineHeight = 24.sp)
        },
    )
}

@Composable
private fun ColumnScope.Claim(state: CardIssueUiState, viewModel: CardIssueViewModel) {
    TwoPanes(
        modifier = Modifier.weight(1f),
        left = {
            PanelLabel(stringResource(R.string.cards_who))
            if (state.handlers.isEmpty()) InlineNote(stringResource(R.string.bus_home_no_handlers), StatusLevel.WARN)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.handlers.forEach { h ->
                    ChoiceTile(h.name, state.handlerId == h.id, { viewModel.selectHandler(h.id) }, icon = DsR.drawable.ms_support_agent)
                }
            }
            InlineNote(stringResource(R.string.cards_who_note), null, icon = DsR.drawable.ms_verified)
            if (state.demo) InlineNote(stringResource(R.string.bus_home_demo_pin), StatusLevel.WARN)
        },
        right = {
            PanelLabel(stringResource(R.string.cards_pin))
            PinDots(6, state.pin.length, Modifier.align(Alignment.CenterHorizontally), error = state.claimMessage == ClaimMessage.WRONG_PIN)
            state.claimMessage?.let { InlineNote(claimText(it), StatusLevel.BAD) }
            PinPad(viewModel::digit, viewModel::deleteDigit, Modifier.fillMaxWidth(), enabled = state.handlerId != null && !state.claiming)
            KioskButton(
                stringResource(if (state.claiming) R.string.cards_claiming else R.string.cards_claim),
                viewModel::claim,
                Modifier.fillMaxWidth(),
                icon = DsR.drawable.ms_contactless,
                style = KioskButtonStyle.GO,
                enabled = state.handlerId != null && state.pin.length == 6 && !state.claiming,
                big = true,
            )
        },
    )
}

@Composable
private fun claimText(message: ClaimMessage) = stringResource(
    when (message) {
        ClaimMessage.WRONG_PIN -> R.string.start_wrong_pin
        ClaimMessage.LOCKED -> R.string.cards_claim_locked
        ClaimMessage.NOT_COORDINATOR -> R.string.cards_claim_not_coordinator
        ClaimMessage.CLOSED -> R.string.cards_session_closed
        ClaimMessage.OFFLINE -> R.string.problem_offline
        ClaimMessage.OTHER -> R.string.problem_other
    },
)

@Composable
private fun ColumnScope.Reading(state: CardIssueUiState, viewModel: CardIssueViewModel) {
    KeepScreenOn()
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    if (activity != null) {
        LaunchedEffect(activity, lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.collectReads(activity) }
        }
    }
    val last = state.reads.firstOrNull()
    TwoPanes(
        modifier = Modifier.weight(1f),
        left = {
            val (bg, level) = when (last?.result) {
                null -> KioskTokens.Panel to null
                CardSendResult.SENT -> BrandColors.TwendeGreen to StatusLevel.OK
                CardSendResult.OFFLINE, CardSendResult.BAD_UID -> BrandColors.Amber to StatusLevel.WARN
                else -> BrandColors.Error to StatusLevel.BAD
            }
            val fg = if (level == StatusLevel.WARN) BrandColors.NightNavy else Color.White
            Box(
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(bg).padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (last == null) {
                        KioskIcon(DsR.drawable.ms_contactless, size = 140.dp, tint = BrandColors.Mint)
                        Text(stringResource(R.string.cards_tap), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 40.sp)
                        Text(stringResource(R.string.cards_tap_hint), fontSize = 19.sp, color = KioskTokens.Muted, textAlign = TextAlign.Center)
                    } else {
                        KioskIcon(
                            if (last.result == CardSendResult.SENT) DsR.drawable.ms_check_circle else DsR.drawable.ms_warning,
                            size = 48.dp,
                            tint = fg,
                        )
                        Text(
                            resultTitle(last.result),
                            fontFamily = Poppins,
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                            lineHeight = 36.sp,
                            color = fg,
                            textAlign = TextAlign.Center,
                        )
                        Text(last.masked, fontSize = 20.sp, color = fg)
                        Text(resultHelp(last.result), fontSize = 18.sp, lineHeight = 24.sp, color = fg, textAlign = TextAlign.Center)
                    }
                }
            }
        },
        right = {
            PanelLabel(stringResource(R.string.cards_read_list, state.reads.count { it.result == CardSendResult.SENT }))
            if (state.reads.isEmpty()) Text(stringResource(R.string.cards_read_none), color = KioskTokens.Muted, fontSize = 16.sp)
            // Takes all the free space and scrolls, so every read of this visit can be seen.
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.reads.forEach { card ->
                    InlineNote(
                        "${timeText(card.atMillis)}  ${card.masked}  ${resultTitle(card.result)}",
                        when (card.result) {
                            CardSendResult.SENT -> StatusLevel.OK
                            CardSendResult.OFFLINE -> StatusLevel.WARN
                            else -> StatusLevel.BAD
                        },
                    )
                }
            }
            if (state.sessionOver) {
                // Nothing more can be sent in this session: the only way on is back to the list.
                KioskButton(
                    stringResource(R.string.cards_back_to_sessions),
                    viewModel::backToSessions,
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_arrow_back,
                    style = KioskButtonStyle.YELLOW,
                )
            } else {
                if (state.helpers) {
                    KioskButton(stringResource(R.string.cards_simulate), viewModel::simulateCard, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_touch_app)
                }
                KioskButton(stringResource(R.string.cards_done), viewModel::backToSessions, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_check)
            }
        },
    )
}

@Composable
private fun resultTitle(result: CardSendResult) = stringResource(
    when (result) {
        CardSendResult.SENT -> R.string.cards_sent
        CardSendResult.OFFLINE -> R.string.cards_offline
        CardSendResult.BAD_UID -> R.string.cards_bad_uid
        CardSendResult.CLOSED -> R.string.cards_closed_short
        CardSendResult.TAKEN_OVER -> R.string.cards_taken_over
        CardSendResult.REFUSED -> R.string.cards_refused
    },
)

@Composable
private fun resultHelp(result: CardSendResult) = stringResource(
    when (result) {
        CardSendResult.SENT -> R.string.cards_sent_help
        CardSendResult.OFFLINE -> R.string.cards_offline_help
        CardSendResult.BAD_UID -> R.string.cards_bad_uid_help
        CardSendResult.CLOSED -> R.string.cards_session_closed
        CardSendResult.TAKEN_OVER -> R.string.cards_taken_over_help
        CardSendResult.REFUSED -> R.string.problem_other
    },
)

private fun untilText(expiresAt: String): String =
    runCatching { timeText(Instant.parse(expiresAt).toEpochMilli()) }.getOrDefault("–")
