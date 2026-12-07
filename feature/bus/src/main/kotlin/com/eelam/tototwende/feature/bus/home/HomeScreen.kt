package com.eelam.tototwende.feature.bus.home

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.designsystem.BigStatusIcon
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.CheckItem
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
import com.eelam.tototwende.core.designsystem.ToolTile
import com.eelam.tototwende.core.model.GpsTestConfig
import com.eelam.tototwende.core.nfc.NfcState
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.device.NetworkKind
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import com.eelam.tototwende.core.designsystem.R as DsR

/**
 * Bus home. First the tablet check (mockup T1): each problem says what is wrong and how
 * to fix it. Then the field tools menu (mockup T20). Field-test build: there is no
 * enrolment yet, and a coordinator may go on to the tools on a tablet that fails the
 * check, because these tools are how candidate tablets get judged.
 */
@Composable
fun HomeScreen(
    onOpenGpsTest: () -> Unit,
    onOpenNfcTest: () -> Unit,
    onOpenRouteRecording: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenCardIssue: () -> Unit,
    onExit: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var continuedAnyway by rememberSaveable { mutableStateOf(false) }
    var reviewCheck by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.refresh() }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    val problems = tabletProblems(state)
    val showCheck = reviewCheck || (problems.isNotEmpty() && !continuedAnyway)

    if (showCheck) {
        TabletCheck(
            state = state,
            problems = problems,
            onCheckAgain = viewModel::refresh,
            onAllowLocation = {
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            },
            onContinue = {
                continuedAnyway = true
                reviewCheck = false
            },
            onBack = if (reviewCheck) ({ reviewCheck = false }) else onExit,
        )
    } else {
        val officePhone by viewModel.officePhone.collectAsStateWithLifecycle()
        var editOffice by rememberSaveable { mutableStateOf(false) }
        if (editOffice) {
            OfficePhoneDialog(
                current = officePhone,
                onSave = { viewModel.saveOfficePhone(it).also { ok -> if (ok) editOffice = false } },
                onDismiss = { editOffice = false },
            )
        }
        FieldToolsMenu(
            state = state,
            officePhone = officePhone,
            onEditOffice = { editOffice = true },
            problemCount = problems.size,
            onOpenGpsTest = onOpenGpsTest,
            onOpenNfcTest = onOpenNfcTest,
            onOpenRouteRecording = onOpenRouteRecording,
            onOpenResults = onOpenResults,
            onOpenCardIssue = onOpenCardIssue,
            onOpenCheck = { reviewCheck = true },
            onExit = onExit,
        )
    }
}

private enum class Problem { ANDROID_OLD, NO_NFC, NFC_OFF, NO_GNSS, NO_PLAY, NO_PERMISSION, LOCATION_OFF }

private fun tabletProblems(state: HomeUiState): List<Problem> = buildList {
    val check = state.deviceCheck
    if (!check.androidVersionOk) add(Problem.ANDROID_OLD)
    if (!check.nfcPresent) add(Problem.NO_NFC) else if (state.nfc == NfcState.OFF) add(Problem.NFC_OFF)
    if (!check.gnssPresent) add(Problem.NO_GNSS)
    if (!check.playServices) add(Problem.NO_PLAY)
    if (!check.locationOn) add(Problem.LOCATION_OFF)
    if (state.gps == GpsStatus.NoPermission) add(Problem.NO_PERMISSION)
}

// ---- T1: tablet check ----------------------------------------------------------------

@Composable
private fun TabletCheck(
    state: HomeUiState,
    problems: List<Problem>,
    onCheckAgain: () -> Unit,
    onAllowLocation: () -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    val passed = problems.isEmpty()
    KioskScaffold(
        topBar = {
            BusTopBar(title = stringResource(R.string.check_screen_title), onBack = onBack) {
                StatPill(stringResource(R.string.check_step), DsR.drawable.ms_checklist)
            }
        },
    ) {
        TwoPanes(
            modifier = Modifier.weight(1f),
            left = {
                BigStatusIcon(
                    level = if (passed) StatusLevel.OK else StatusLevel.BAD,
                    icon = if (passed) DsR.drawable.ms_verified else DsR.drawable.ms_error,
                )
                Text(
                    stringResource(if (passed) R.string.check_passed_title else R.string.check_failed_title),
                    fontFamily = Poppins,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                )
                Text(
                    if (passed) {
                        stringResource(R.string.check_passed_body)
                    } else {
                        pluralStringResource(R.plurals.check_failed_body, problems.size, problems.size)
                    },
                    fontSize = 18.sp,
                    color = KioskTokens.Muted,
                )
                Grow()
                if (passed) {
                    KioskButton(
                        stringResource(R.string.check_continue),
                        onContinue,
                        Modifier.fillMaxWidth(),
                        trailingIcon = DsR.drawable.ms_arrow_forward,
                        style = KioskButtonStyle.GO,
                        big = true,
                    )
                } else {
                    KioskButton(
                        stringResource(R.string.check_again),
                        onCheckAgain,
                        Modifier.fillMaxWidth(),
                        icon = DsR.drawable.ms_refresh,
                        style = KioskButtonStyle.GO,
                        big = true,
                    )
                    KioskButton(
                        stringResource(R.string.check_continue_anyway),
                        onContinue,
                        Modifier.fillMaxWidth(),
                        trailingIcon = DsR.drawable.ms_arrow_forward,
                    )
                }
                InlineNote(
                    stringResource(R.string.check_help),
                    level = null,
                    icon = DsR.drawable.ms_support_agent,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            },
            right = {
                PanelLabel(stringResource(R.string.check_list_title))
                problems.forEach { ProblemRow(it, onAllowLocation) }
                val passes = passingChecks(problems)
                if (passes.isNotEmpty()) {
                    CheckItem(StatusLevel.OK, passes.map { stringResource(it) }.joinToString(" · "))
                }
            },
        )
    }
}

@Composable
private fun passingChecks(problems: List<Problem>): List<Int> = buildList {
    if (Problem.ANDROID_OLD !in problems) add(R.string.pass_android)
    if (Problem.NO_NFC !in problems && Problem.NFC_OFF !in problems) add(R.string.pass_nfc)
    if (Problem.NO_GNSS !in problems) add(R.string.pass_gps)
    if (Problem.NO_PLAY !in problems) add(R.string.pass_play)
    if (Problem.LOCATION_OFF !in problems && Problem.NO_PERMISSION !in problems) add(R.string.pass_location)
}

@Composable
private fun ProblemRow(problem: Problem, onAllowLocation: () -> Unit) {
    val context = LocalContext.current
    when (problem) {
        Problem.ANDROID_OLD -> CheckItem(
            StatusLevel.BAD,
            stringResource(R.string.problem_android_title, Build.VERSION.RELEASE),
            body = stringResource(R.string.problem_android_body),
        )
        Problem.NO_NFC -> CheckItem(
            StatusLevel.BAD,
            stringResource(R.string.problem_no_nfc_title),
            body = stringResource(R.string.problem_no_nfc_body),
        )
        Problem.NFC_OFF -> CheckItem(
            StatusLevel.BAD,
            stringResource(R.string.problem_nfc_off_title),
            body = stringResource(R.string.problem_nfc_off_body),
        ) {
            FixSteps(stringResource(R.string.problem_nfc_off_steps))
            KioskButton(
                stringResource(R.string.open_nfc_settings),
                { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) },
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = DsR.drawable.ms_nfc,
                style = KioskButtonStyle.WHITE,
            )
        }
        Problem.NO_GNSS -> CheckItem(
            StatusLevel.BAD,
            stringResource(R.string.problem_no_gps_title),
            body = stringResource(R.string.problem_no_gps_body),
        )
        Problem.NO_PLAY -> CheckItem(
            StatusLevel.BAD,
            stringResource(R.string.problem_no_play_title),
            body = stringResource(R.string.problem_no_play_body),
        )
        Problem.LOCATION_OFF -> CheckItem(
            StatusLevel.BAD,
            stringResource(R.string.problem_location_off_title),
            body = stringResource(R.string.problem_location_off_body),
        ) {
            FixSteps(stringResource(R.string.problem_location_off_steps))
            KioskButton(
                stringResource(R.string.open_location_settings),
                { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = DsR.drawable.ms_location_on,
                style = KioskButtonStyle.WHITE,
            )
        }
        Problem.NO_PERMISSION -> CheckItem(
            StatusLevel.BAD,
            stringResource(R.string.problem_permission_title),
            body = stringResource(R.string.location_permission_rationale),
        ) {
            KioskButton(
                stringResource(R.string.allow_location),
                onAllowLocation,
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = DsR.drawable.ms_my_location,
                style = KioskButtonStyle.WHITE,
            )
        }
    }
}

@Composable
private fun FixSteps(text: String) {
    Text(text, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 6.dp))
}

// ---- T20: field tools menu -------------------------------------------------------------

@Composable
private fun FieldToolsMenu(
    state: HomeUiState,
    officePhone: String?,
    onEditOffice: () -> Unit,
    problemCount: Int,
    onOpenGpsTest: () -> Unit,
    onOpenNfcTest: () -> Unit,
    onOpenRouteRecording: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenCardIssue: () -> Unit,
    onOpenCheck: () -> Unit,
    onExit: () -> Unit,
) {
    val noLocation = state.gps == GpsStatus.NoPermission
    KioskScaffold(
        topBar = {
            BusTopBar(title = stringResource(R.string.home_title), onBack = onExit) { HealthPills(state) }
        },
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // The grid needs a tablet's height; a phone-sized screen gets a scrolling list.
            val wide = maxWidth >= 640.dp && maxHeight >= 480.dp
            val tiles: List<@Composable (Modifier) -> Unit> = listOf(
                { m ->
                    ToolTile(
                        title = stringResource(R.string.open_gps_test),
                        detail = stringResource(R.string.tool_gps_detail),
                        icon = DsR.drawable.ms_my_location,
                        iconBackground = BrandColors.TwendeGreen,
                        onClick = onOpenGpsTest,
                        enabled = !noLocation,
                        modifier = m,
                    )
                },
                { m ->
                    ToolTile(
                        title = stringResource(R.string.open_route_recording),
                        detail = stringResource(R.string.tool_route_detail),
                        icon = DsR.drawable.ms_route,
                        iconBackground = BrandColors.BusYellow,
                        iconTint = BrandColors.NightNavy,
                        onClick = onOpenRouteRecording,
                        enabled = !noLocation,
                        footer = state.recordingRoute?.let { stringResource(R.string.recording_banner, it) },
                        modifier = m,
                    )
                },
                { m ->
                    ToolTile(
                        title = stringResource(R.string.open_nfc_test),
                        detail = stringResource(R.string.tool_nfc_detail),
                        icon = DsR.drawable.ms_contactless,
                        iconBackground = BrandColors.Blue,
                        onClick = onOpenNfcTest,
                        enabled = state.nfc != NfcState.NOT_PRESENT,
                        modifier = m,
                    )
                },
                { m ->
                    ToolTile(
                        title = stringResource(R.string.open_results),
                        detail = stringResource(R.string.tool_results_detail),
                        icon = DsR.drawable.ms_list_alt,
                        iconBackground = Color(0x40FFFFFF),
                        onClick = onOpenResults,
                        footer = if (state.pendingUploads > 0) {
                            pluralStringResource(R.plurals.pending_count, state.pendingUploads, state.pendingUploads)
                        } else {
                            null
                        },
                        modifier = m,
                    )
                },
                { m ->
                    ToolTile(
                        title = stringResource(R.string.cards_title),
                        detail = stringResource(R.string.cards_tool_detail),
                        icon = DsR.drawable.ms_key,
                        iconBackground = BrandColors.TwendeGreen,
                        onClick = onOpenCardIssue,
                        enabled = state.enrolled && (state.nfc != NfcState.NOT_PRESENT || state.helpers),
                        footer = if (state.enrolled) null else stringResource(R.string.cards_tool_needs_enrol),
                        modifier = m,
                    )
                },
                { m ->
                    ToolTile(
                        title = stringResource(R.string.office_tool_title),
                        detail = stringResource(R.string.office_tool_detail),
                        icon = DsR.drawable.ms_call,
                        iconBackground = BrandColors.Error,
                        onClick = onEditOffice,
                        enabled = state.enrolled,
                        footer = when {
                            !state.enrolled -> stringResource(R.string.cards_tool_needs_enrol)
                            else -> officePhone ?: stringResource(R.string.office_tool_not_set)
                        },
                        modifier = m,
                    )
                },
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (wide) Modifier.fillMaxHeight() else Modifier.verticalScroll(rememberScrollState())),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (wide) {
                    tiles.chunked(if (tiles.size > 4) 3 else 2).forEach { pair ->
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            pair.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                        }
                    }
                } else {
                    tiles.forEach { it(Modifier.fillMaxWidth().heightIn(min = 120.dp)) }
                }
                MenuFooter(wide, problemCount, onOpenCheck, onExit)
            }
        }
    }
}

/** Sets the school office number shown with Emergency. [onSave] answers false for a bad number. */
@Composable
private fun OfficePhoneDialog(current: String?, onSave: (String?) -> Boolean, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(current.orEmpty()) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.office_tool_title)) },
        text = {
            // Scrolls: on a small screen the keyboard leaves little room under the field.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (invalid) InlineNote(stringResource(R.string.office_dialog_invalid), StatusLevel.BAD)
                Text(stringResource(R.string.office_dialog_body))
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it.take(PHONE_MAX)
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.office_dialog_label)) },
                    singleLine = true,
                    isError = invalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { invalid = !onSave(value) }) { Text(stringResource(R.string.office_save)) }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.office_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

private const val PHONE_MAX = 20

@Composable
private fun MenuFooter(wide: Boolean, problemCount: Int, onOpenCheck: () -> Unit, onExit: () -> Unit) {
    val note: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (problemCount > 0) {
                InlineNote(
                    pluralStringResource(R.plurals.menu_check_failed, problemCount, problemCount),
                    level = StatusLevel.WARN,
                )
            }
            Text(stringResource(R.string.menu_note), fontSize = 15.sp, color = KioskTokens.Muted)
        }
    }
    val checkButton: @Composable (Modifier) -> Unit = { m ->
        KioskButton(stringResource(R.string.menu_tablet_check), onOpenCheck, m, icon = DsR.drawable.ms_checklist)
    }
    val exitButton: @Composable (Modifier) -> Unit = { m ->
        KioskButton(stringResource(R.string.menu_exit), onExit, m, icon = DsR.drawable.ms_logout)
    }
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            note(Modifier.weight(1f))
            checkButton(Modifier.width(220.dp))
            exitButton(Modifier.width(240.dp))
        }
    } else {
        note(Modifier.fillMaxWidth())
        checkButton(Modifier.fillMaxWidth())
        exitButton(Modifier.fillMaxWidth())
    }
}

/** Health pills across the top bar (mockup T4): GPS, NFC, network, battery. */
@Composable
private fun HealthPills(state: HomeUiState) {
    val threshold = GpsTestConfig().thresholdMeters
    val gps = state.gps
    val (gpsText, gpsTone) = when (gps) {
        GpsStatus.NoPermission -> stringResource(R.string.pill_gps_not_allowed) to PillTone.BAD
        GpsStatus.LocationOff -> stringResource(R.string.pill_gps_off) to PillTone.BAD
        GpsStatus.Searching -> stringResource(R.string.pill_gps_searching) to PillTone.WARN
        GpsStatus.Error -> stringResource(R.string.pill_gps_error) to PillTone.BAD
        is GpsStatus.Fix -> {
            val accuracy = gps.accuracyM
            if (accuracy == null) {
                stringResource(R.string.pill_gps_searching) to PillTone.WARN
            } else {
                stringResource(R.string.pill_gps_m, accuracy) to if (accuracy < threshold) PillTone.OK else PillTone.WARN
            }
        }
    }
    StatPill(
        gpsText,
        if (gpsTone == PillTone.OK) DsR.drawable.ms_my_location else DsR.drawable.ms_location_searching,
        tone = gpsTone,
    )
    when (state.nfc) {
        NfcState.ON -> StatPill(stringResource(R.string.pill_nfc_on), DsR.drawable.ms_nfc, tone = PillTone.OK)
        NfcState.OFF -> StatPill(stringResource(R.string.pill_nfc_off), DsR.drawable.ms_nfc, tone = PillTone.BAD)
        NfcState.NOT_PRESENT -> StatPill(stringResource(R.string.pill_nfc_none), DsR.drawable.ms_nfc, tone = PillTone.BAD)
    }
    when (state.network) {
        null -> Unit
        // No network is a warning, not an error: results wait on the tablet and upload later.
        NetworkKind.NONE -> StatPill(stringResource(R.string.pill_offline), DsR.drawable.ms_wifi_off, tone = PillTone.WARN)
        NetworkKind.WIFI -> StatPill(stringResource(R.string.value_wifi), DsR.drawable.ms_wifi, tone = PillTone.OK)
        NetworkKind.CELLULAR -> StatPill(stringResource(R.string.value_mobile), DsR.drawable.ms_signal_cellular_alt, tone = PillTone.OK)
        NetworkKind.OTHER -> StatPill(stringResource(R.string.pill_online), DsR.drawable.ms_signal_cellular_alt, tone = PillTone.OK)
    }
    state.battery?.let { battery ->
        val tone = when {
            battery.charging || battery.percent >= 50 -> PillTone.NEUTRAL
            battery.percent >= 20 -> PillTone.WARN
            else -> PillTone.BAD
        }
        StatPill(
            if (battery.charging) {
                stringResource(R.string.pill_battery_charging, battery.percent)
            } else {
                stringResource(R.string.pill_battery, battery.percent)
            },
            when {
                battery.charging -> DsR.drawable.ms_battery_charging_full
                battery.percent < 20 -> DsR.drawable.ms_battery_alert
                else -> DsR.drawable.ms_battery_full
            },
            tone = tone,
        )
    }
}
