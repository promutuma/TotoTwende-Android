package com.eelam.tototwende.feature.bus.trip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.designsystem.ChoiceTile
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.core.designsystem.PillTone
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatPill
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.nfc.NfcState
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.device.NetworkKind
import com.eelam.tototwende.feature.bus.session.SessionProblem
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.PinDots
import com.eelam.tototwende.feature.bus.ui.PinPad
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import java.text.DateFormat
import java.util.Date
import com.eelam.tototwende.core.designsystem.R as DsR

/**
 * Bus mode home, before a trip (notes 07 §2.2, mockup T2): status chips, route,
 * handler and PIN, Start trip. Field tools sit behind the coordinator PIN.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BusHomeScreen(
    onTripRunning: () -> Unit,
    onFieldTools: () -> Unit,
    onDiagnostics: () -> Unit,
    viewModel: BusHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val trip by viewModel.activeTrip.collectAsStateWithLifecycle()
    var askCoordinator by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(trip?.id) { if (trip != null) onTripRunning() }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.startGps()
        onPauseOrDispose { }
    }

    KioskScaffold(
        topBar = {
            BusTopBar(stringResource(R.string.bus_home_title)) { StatusPills(status) }
        },
    ) {
        val config = state.config
        if (config == null) {
            WaitingForConfig(state.refreshing, state.refreshProblem, viewModel::refresh, onDiagnostics)
            return@KioskScaffold
        }
        TwoPanes(
            modifier = Modifier.weight(1f),
            left = {
                PanelLabel(stringResource(R.string.bus_home_route))
                if (config.routes.isEmpty()) {
                    InlineNote(stringResource(R.string.bus_home_no_routes), StatusLevel.WARN)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    config.routes.forEach { route ->
                        val version = state.routes.firstOrNull { it.routeId == route.id }
                        ChoiceTile(
                            text = "${route.name} · ${directionLabel(route.direction)}" +
                                (version?.let { " · v${it.version}" } ?: ""),
                            selected = state.selectedRouteId == route.id,
                            onClick = { viewModel.selectRoute(route.id) },
                            icon = DsR.drawable.ms_route,
                        )
                    }
                }
                PanelLabel(stringResource(R.string.bus_home_handler))
                if (config.handlers.isEmpty()) {
                    InlineNote(stringResource(R.string.bus_home_no_handlers), StatusLevel.WARN)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    config.handlers.forEach { handler ->
                        ChoiceTile(
                            text = handler.name,
                            selected = state.selectedHandlerId == handler.id,
                            onClick = { viewModel.selectHandler(handler.id) },
                            icon = DsR.drawable.ms_support_agent,
                        )
                    }
                }
                Grow()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KioskButton(stringResource(R.string.bus_home_field_tools), { askCoordinator = true }, Modifier.weight(1f), icon = DsR.drawable.ms_lock)
                    KioskButton(stringResource(R.string.bus_home_diagnostics), onDiagnostics, Modifier.weight(1f), icon = DsR.drawable.ms_list_alt)
                    KioskButton(
                        stringResource(if (state.refreshing) R.string.bus_home_refreshing else R.string.bus_home_refresh),
                        viewModel::refresh,
                        Modifier.weight(1f),
                        icon = DsR.drawable.ms_sync,
                        enabled = !state.refreshing,
                    )
                }
                state.refreshProblem?.let { InlineNote(problemText(it), StatusLevel.WARN) }
            },
            right = {
                PanelLabel(stringResource(R.string.bus_home_pin))
                if (state.demo) InlineNote(stringResource(R.string.bus_home_demo_pin), StatusLevel.WARN)
                PinDots(6, state.pin.length, Modifier.align(Alignment.CenterHorizontally), error = state.message == HomeMessage.WrongPin)
                when (val m = state.message) {
                    HomeMessage.WrongPin -> InlineNote(stringResource(R.string.start_wrong_pin), StatusLevel.BAD)
                    HomeMessage.HandlerLocked -> InlineNote(stringResource(R.string.start_locked), StatusLevel.BAD)
                    HomeMessage.OtherTripActive -> InlineNote(stringResource(R.string.start_other_trip), StatusLevel.WARN)
                    is HomeMessage.Refused -> InlineNote(stringResource(R.string.start_refused, m.detail.orEmpty()), StatusLevel.BAD)
                    HomeMessage.NeedGpsAndNfc -> InlineNote(stringResource(R.string.start_need_gps_nfc), StatusLevel.WARN)
                    null -> Unit
                }
                PinPad(viewModel::digit, viewModel::deleteDigit, Modifier.fillMaxWidth(), enabled = state.selectedHandlerId != null)
                if (!(status.gpsOn && status.gpsPermission) || (status.nfc != NfcState.ON && !state.debug)) {
                    InlineNote(stringResource(R.string.start_need_gps_nfc), StatusLevel.WARN)
                }
                KioskButton(
                    stringResource(if (state.starting) R.string.start_trip_running else R.string.start_trip),
                    viewModel::start,
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_play_arrow,
                    style = KioskButtonStyle.GO,
                    enabled = viewModel.canStart(status),
                    big = true,
                )
            },
        )
    }

    if (askCoordinator) {
        CoordinatorPinDialog(
            wrong = state.coordinatorPinWrong,
            onSubmit = { pin ->
                if (viewModel.checkCoordinatorPin(pin)) {
                    askCoordinator = false
                    onFieldTools()
                }
            },
            onDismiss = {
                askCoordinator = false
                viewModel.clearCoordinatorError()
            },
        )
    }
}

@Composable
private fun StatusPills(status: TabletStatus) {
    val acc = status.accuracyM
    StatPill(
        text = when {
            !status.gpsPermission || !status.gpsOn -> stringResource(R.string.pill_gps_off)
            acc == null -> stringResource(R.string.pill_gps_wait)
            else -> stringResource(R.string.pill_gps_m, acc)
        },
        icon = DsR.drawable.ms_satellite_alt,
        tone = when {
            !status.gpsPermission || !status.gpsOn -> PillTone.BAD
            acc == null -> PillTone.NEUTRAL
            acc < 5 -> PillTone.OK
            acc < 15 -> PillTone.WARN
            else -> PillTone.BAD
        },
    )
    StatPill(
        stringResource(if (status.nfc == NfcState.ON) R.string.pill_nfc_on else R.string.pill_nfc_off),
        DsR.drawable.ms_nfc,
        tone = if (status.nfc == NfcState.ON) PillTone.OK else PillTone.BAD,
    )
    StatPill(
        stringResource(if (status.network == NetworkKind.NONE) R.string.pill_offline else R.string.pill_online),
        if (status.network == NetworkKind.NONE) DsR.drawable.ms_wifi_off else DsR.drawable.ms_wifi,
        tone = if (status.network == NetworkKind.NONE) PillTone.WARN else PillTone.OK,
    )
    status.battery?.let {
        StatPill(
            "${it.percent}%",
            if (it.charging) DsR.drawable.ms_battery_charging_full else DsR.drawable.ms_battery_full,
            tone = if (it.percent < 20 && !it.charging) PillTone.BAD else PillTone.NEUTRAL,
        )
    }
    StatPill(
        stringResource(R.string.pill_queue, status.pending),
        if (status.pending == 0) DsR.drawable.ms_cloud_done else DsR.drawable.ms_cloud_upload,
        tone = if (status.pending > 500) PillTone.WARN else PillTone.NEUTRAL,
    )
}

@Composable
private fun WaitingForConfig(refreshing: Boolean, problem: SessionProblem?, onRetry: () -> Unit, onDiagnostics: () -> Unit) {
    Text(stringResource(R.string.bus_home_waiting_title), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 28.sp)
    Text(stringResource(R.string.bus_home_waiting_body), fontSize = 18.sp, color = KioskTokens.Muted)
    problem?.let { InlineNote(problemText(it), StatusLevel.WARN) }
    KioskButton(
        stringResource(if (refreshing) R.string.bus_home_refreshing else R.string.bus_home_refresh),
        onRetry,
        icon = DsR.drawable.ms_refresh,
        style = KioskButtonStyle.GO,
        enabled = !refreshing,
    )
    KioskButton(stringResource(R.string.bus_home_diagnostics), onDiagnostics, icon = DsR.drawable.ms_list_alt)
}

@Composable
internal fun problemText(problem: SessionProblem) = stringResource(
    when (problem) {
        SessionProblem.OFFLINE -> R.string.problem_offline
        SessionProblem.UPDATE_REQUIRED -> R.string.problem_update
        SessionProblem.SUSPENDED -> R.string.problem_suspended
        SessionProblem.NOT_ENROLLED, SessionProblem.REVOKED -> R.string.problem_not_enrolled
        SessionProblem.OTHER -> R.string.problem_other
    },
)

@Composable
internal fun directionLabel(direction: String) =
    stringResource(if (direction == "am") R.string.direction_am else R.string.direction_pm)

@Composable
private fun CoordinatorPinDialog(wrong: Boolean, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.coordinator_pin_title)) },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                label = { Text(stringResource(R.string.coordinator_pin_label)) },
                isError = wrong,
                supportingText = if (wrong) ({ Text(stringResource(R.string.coordinator_pin_wrong)) }) else null,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
        },
        confirmButton = { TextButton(onClick = { onSubmit(pin) }, enabled = pin.length == 6) { Text(stringResource(R.string.coordinator_pin_open)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

internal fun timeText(millis: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
