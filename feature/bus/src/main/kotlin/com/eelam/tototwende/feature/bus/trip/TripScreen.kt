package com.eelam.tototwende.feature.bus.trip

import com.eelam.tototwende.core.database.bus.SyncStatus
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.CountTile
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.Panel
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatPill
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.kiosk.BusKiosk
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.KeepScreenOn
import com.eelam.tototwende.feature.bus.ui.rememberTapFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.eelam.tototwende.core.designsystem.R as DsR

/**
 * The tap screen (notes 07 §2.2, mockups T3 to T8): a full-screen "Tap card" target;
 * on a read, the child's first name and last initial, their stop and BOARDED or
 * DROPPED OFF, with colour, sound and vibration. Counters, next stop, Manifest, delay,
 * breakdown, End trip, and a press-and-hold Emergency button. While the bus moves
 * (N8) only taps and Emergency work.
 */
@Composable
fun TripScreen(
    onManifest: () -> Unit,
    onEndTrip: () -> Unit,
    onTripGone: () -> Unit,
    viewModel: TripViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lastTap by viewModel.lastTap.collectAsStateWithLifecycle()
    val seq by viewModel.tapSeq.collectAsStateWithLifecycle()
    val ended by viewModel.tripEnded.collectAsStateWithLifecycle(initialValue = false)
    var simulate by rememberSaveable { mutableStateOf(false) }
    val report by viewModel.report.collectAsStateWithLifecycle()
    val officePhone by viewModel.officePhone.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    KeepScreenOn()
    LaunchedEffect(ended) { if (ended) onTripGone() }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }

    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    if (activity != null) {
        LaunchedEffect(activity, lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.collectReads(activity) }
        }
    }
    val feedback = rememberTapFeedback()
    LaunchedEffect(seq) {
        val tap = lastTap ?: return@LaunchedEffect
        when (tap.result) {
            LocalResult.OK -> feedback.success()
            LocalResult.DUPLICATE_TAP -> Unit // silent
            else -> feedback.failure()
        }
    }

    val trip = state.trip
    KioskScaffold(
        topBar = {
            BusTopBar(trip?.let { "${it.routeName} · ${directionLabel(it.direction)}" } ?: stringResource(R.string.trip_title)) {
                trip?.let { StatPill(it.handlerName, DsR.drawable.ms_support_agent) }
                if (trip?.startStatus == "pending") StatPill(stringResource(R.string.trip_offline_start), DsR.drawable.ms_cloud_off)
            }
        },
    ) {
        if (state.moving) {
            InlineNote(stringResource(R.string.trip_moving), StatusLevel.WARN, Modifier.fillMaxWidth())
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            val showTap = lastTap?.takeIf { now - it.atMillis < 6_000 }
            TapTarget(showTap, Modifier.weight(1f).fillMaxHeight())
            Column(
                Modifier.width(360.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CountTile(state.expected.toString(), stringResource(R.string.trip_expected), DsR.drawable.ms_checklist, Modifier.weight(1f))
                    CountTile(state.onBus.toString(), stringResource(R.string.trip_on_bus), DsR.drawable.ms_directions_bus, Modifier.weight(1f))
                    CountTile(state.droppedOff.toString(), stringResource(R.string.trip_dropped), DsR.drawable.ms_check_circle, Modifier.weight(1f))
                }
                state.nextStop?.let {
                    Panel(padding = 12.dp) {
                        Text(stringResource(R.string.trip_next_stop), color = KioskTokens.Muted, fontSize = 14.sp)
                        Text(it.name, fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
                    }
                }
                KioskButton(stringResource(R.string.trip_manifest), onManifest, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_list_alt)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KioskButton(stringResource(R.string.trip_delay), { viewModel.reportEvent("delay") }, Modifier.weight(1f), icon = DsR.drawable.ms_schedule)
                    KioskButton(
                        stringResource(R.string.trip_breakdown),
                        { viewModel.reportEvent("breakdown") },
                        Modifier.weight(1f),
                        icon = DsR.drawable.ms_warning,
                    )
                }
                KioskButton(
                    stringResource(R.string.trip_end),
                    onEndTrip,
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_stop_circle,
                    style = KioskButtonStyle.YELLOW,
                    enabled = !state.moving,
                )
                EmergencyButton(onTriggered = { viewModel.reportEvent("emergency") })
                if (state.debug) {
                    KioskButton(stringResource(R.string.trip_simulate_tap), { simulate = true }, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_touch_app)
                }
            }
        }
    }

    if (simulate) {
        SimulateTapDialog(
            riders = state.manifest,
            onPick = {
                simulate = false
                viewModel.simulateTap(it)
            },
            onDismiss = { simulate = false },
        )
    }
    report?.let { shown ->
        val emergency = shown.kind == "emergency"
        val context = LocalContext.current
        val phone = officePhone.takeIf { emergency }
        val canDial = remember(phone) { phone != null && BusKiosk.canDial(context, phone) }
        AlertDialog(
            onDismissRequest = viewModel::closeReport,
            title = { Text(stringResource(if (emergency) R.string.event_emergency_title else R.string.event_saved_title)) },
            text = {
                // Scrolls on small screens; the buttons below always stay in view.
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // The number first: it is what the handler needs in an emergency.
                    phone?.let { OfficeNumber(it, canDial) }
                    Text(stringResource(if (emergency) R.string.event_emergency_body else R.string.event_saved_body))
                    when (shown.syncStatus) {
                        SyncStatus.SYNCED -> InlineNote(stringResource(R.string.event_status_sent), StatusLevel.OK)
                        SyncStatus.REJECTED -> InlineNote(stringResource(R.string.event_status_refused), StatusLevel.BAD)
                        else -> InlineNote(stringResource(R.string.event_status_waiting), StatusLevel.WARN, icon = DsR.drawable.ms_cloud_upload)
                    }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (phone != null && canDial) {
                        KioskButton(
                            stringResource(R.string.emergency_call),
                            { runCatching { context.startActivity(BusKiosk.dialIntent(phone)) } },
                            Modifier.fillMaxWidth(),
                            icon = DsR.drawable.ms_call,
                            style = KioskButtonStyle.DANGER,
                        )
                    }
                    TextButton(onClick = viewModel::closeReport) { Text(stringResource(R.string.ok)) }
                }
            },
        )
    }
}

/** The school office number, large. Without a way to call from here, how to reach it. */
@Composable
private fun OfficeNumber(phone: String, canDial: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.emergency_office_label), fontSize = 16.sp, color = KioskTokens.Muted)
        Text(phone, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, softWrap = false)
        if (!canDial) InlineNote(stringResource(R.string.emergency_call_other_phone), StatusLevel.WARN, icon = DsR.drawable.ms_call)
    }
}

@Composable
private fun TapTarget(tap: TapView?, modifier: Modifier) {
    val (bg, level) = when (tap?.result) {
        null -> KioskTokens.Panel to null
        LocalResult.OK -> BrandColors.TwendeGreen to StatusLevel.OK
        LocalResult.DUPLICATE_TAP -> KioskTokens.PanelStrong to null
        LocalResult.CARD_INACTIVE -> BrandColors.Error to StatusLevel.BAD
        else -> BrandColors.Amber to StatusLevel.WARN
    }
    Box(modifier.clip(RoundedCornerShape(24.dp)).background(bg).padding(24.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(tap, label = "tap") { shown ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    shown == null -> {
                        KioskIcon(DsR.drawable.ms_contactless, size = 160.dp, tint = BrandColors.Mint)
                        Text(stringResource(R.string.trip_tap_card), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 44.sp)
                        Text(stringResource(R.string.trip_tap_hint), fontSize = 20.sp, color = KioskTokens.Muted, textAlign = TextAlign.Center)
                    }
                    shown.result == LocalResult.DUPLICATE_TAP -> {
                        Text(stringResource(R.string.tap_duplicate, shown.name.orEmpty()), fontSize = 24.sp, color = KioskTokens.Muted)
                    }
                    else -> {
                        val dark = level == StatusLevel.WARN
                        val fg = if (dark) BrandColors.NightNavy else Color.White
                        KioskIcon(
                            if (shown.result == LocalResult.OK) DsR.drawable.ms_check_circle else DsR.drawable.ms_warning,
                            size = 96.dp,
                            tint = fg,
                        )
                        shown.name?.let { Text(it, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 56.sp, color = fg) }
                        Text(
                            resultHeadline(shown),
                            fontFamily = Poppins,
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            color = fg,
                            textAlign = TextAlign.Center,
                        )
                        shown.stopName?.let { Text(it, fontSize = 24.sp, color = fg) }
                        resultHelp(shown)?.let { Text(it, fontSize = 20.sp, color = fg, textAlign = TextAlign.Center) }
                    }
                }
            }
        }
    }
}

@Composable
private fun resultHeadline(tap: TapView) = when (tap.result) {
    LocalResult.OK, LocalResult.WRONG_ROUTE ->
        stringResource(if (tap.kind == TapKind.ALIGHT) R.string.tap_dropped_off else R.string.tap_boarded)
    LocalResult.UNKNOWN_CARD -> stringResource(R.string.tap_unknown)
    LocalResult.CARD_INACTIVE -> stringResource(R.string.tap_inactive)
    LocalResult.NO_CONSENT -> stringResource(R.string.tap_no_consent)
    LocalResult.DUPLICATE_TAP -> ""
}

@Composable
private fun resultHelp(tap: TapView) = when (tap.result) {
    LocalResult.UNKNOWN_CARD -> stringResource(R.string.tap_unknown_help)
    LocalResult.CARD_INACTIVE -> stringResource(R.string.tap_inactive_help)
    LocalResult.WRONG_ROUTE -> stringResource(R.string.tap_wrong_route_help)
    LocalResult.NO_CONSENT -> stringResource(R.string.tap_no_consent_help)
    else -> null
}

/** Press and hold for 3 s (notes 07 §2.2), so it is not set off by accident. */
@Composable
private fun EmergencyButton(onTriggered: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.trip_emergency_hold)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(BrandColors.Error.copy(alpha = 0.35f))
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val job = scope.launch {
                            progress.animateTo(1f, tween(3_000, easing = LinearEasing))
                            onTriggered()
                        }
                        tryAwaitRelease()
                        job.cancel()
                        scope.launch { progress.snapTo(0f) }
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth(progress.value).height(72.dp).background(BrandColors.Error))
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KioskIcon(DsR.drawable.ms_warning, size = 28.dp)
            Text(label, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
    }
}

@Composable
private fun SimulateTapDialog(riders: List<ManifestRow>, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.trip_simulate_tap)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Text(
                        stringResource(R.string.simulate_unknown),
                        Modifier.fillMaxWidth().clickable { onPick(null) }.padding(vertical = 12.dp),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(riders, key = { it.student.id }) { row ->
                    Text(
                        "${row.student.firstName} ${row.student.lastInitial}. · ${row.stopName.orEmpty()}",
                        Modifier.fillMaxWidth().clickable { onPick(row.student.id) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
