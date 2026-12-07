package com.eelam.tototwende.feature.bus.route

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.database.SyncStatus
import com.eelam.tototwende.core.designsystem.BrandColors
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
import com.eelam.tototwende.core.model.GeoPoint
import com.eelam.tototwende.core.model.RouteRecordingConfig
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.device.NetworkKind
import com.eelam.tototwende.feature.bus.gpstest.metres
import com.eelam.tototwende.feature.bus.nfctest.percent
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.FillScrollColumn
import com.eelam.tototwende.feature.bus.ui.KeepScreenOn
import com.eelam.tototwende.feature.bus.ui.TwoPaneMinWidth
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import com.eelam.tototwende.core.designsystem.R as DsR

private val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Africa/Nairobi"))

@Composable
fun RouteRecordingScreen(
    onBack: () -> Unit,
    viewModel: RouteRecordingViewModel = hiltViewModel(),
) {
    val state by viewModel.recorderState.collectAsStateWithLifecycle()
    val syncStatus by viewModel.finishedSyncStatus.collectAsStateWithLifecycle()

    val title = when (val s = state) {
        RecorderState.Idle -> stringResource(R.string.route_title)
        is RecorderState.Recording -> stringResource(R.string.route_title_at, s.routeName, directionText(s.direction))
        is RecorderState.Finished -> stringResource(R.string.route_title_at, s.routeName, directionText(s.direction))
    }

    KioskScaffold(
        topBar = {
            // While recording, back just leaves the screen: recording continues in the
            // background and the field tools menu shows it on the route tile.
            BusTopBar(title = title, onBack = onBack) {
                when (val s = state) {
                    is RecorderState.Recording -> {
                        GpsPill(s.lastAccuracyM)
                        NetworkPill(s.network)
                    }
                    is RecorderState.Finished -> SyncPill(syncStatus)
                    RecorderState.Idle -> Unit
                }
            }
        },
    ) {
        when (val s = state) {
            RecorderState.Idle -> SetupContent(viewModel, Modifier.weight(1f))
            is RecorderState.Recording -> RecordingContent(s, viewModel, Modifier.weight(1f))
            is RecorderState.Finished -> FinishedContent(
                state = s,
                syncStatus = syncStatus,
                onRecordAnother = viewModel::recordAnother,
                onDone = {
                    viewModel.done()
                    onBack()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun directionText(direction: Direction) =
    stringResource(if (direction == Direction.AM) R.string.direction_am else R.string.direction_pm)

@Composable
private fun GpsPill(accuracy: Double?) {
    val threshold = RouteRecordingConfig().maxShapeAccuracyM
    when {
        accuracy == null -> StatPill(stringResource(R.string.pill_gps_searching), DsR.drawable.ms_location_searching, tone = PillTone.WARN)
        accuracy < 5.0 -> StatPill(stringResource(R.string.pill_gps_m, accuracy), DsR.drawable.ms_my_location, tone = PillTone.OK)
        accuracy <= threshold -> StatPill(stringResource(R.string.pill_gps_m, accuracy), DsR.drawable.ms_location_searching, tone = PillTone.WARN)
        else -> StatPill(stringResource(R.string.pill_gps_m, accuracy), DsR.drawable.ms_location_searching, tone = PillTone.BAD)
    }
}

@Composable
private fun NetworkPill(network: NetworkKind?) {
    when (network) {
        null, NetworkKind.NONE -> StatPill(stringResource(R.string.pill_offline), DsR.drawable.ms_wifi_off, tone = PillTone.WARN)
        NetworkKind.WIFI -> StatPill(stringResource(R.string.value_wifi), DsR.drawable.ms_wifi, tone = PillTone.OK)
        NetworkKind.CELLULAR, NetworkKind.OTHER ->
            StatPill(stringResource(R.string.pill_online), DsR.drawable.ms_signal_cellular_alt, tone = PillTone.OK)
    }
}

@Composable
private fun SyncPill(syncStatus: String?) {
    when (syncStatus) {
        SyncStatus.SYNCED -> StatPill(stringResource(R.string.results_uploaded), DsR.drawable.ms_cloud_done, tone = PillTone.OK)
        SyncStatus.REJECTED -> StatPill(stringResource(R.string.pill_rejected), DsR.drawable.ms_cloud_off, tone = PillTone.BAD)
        else -> StatPill(stringResource(R.string.pill_waiting_upload), DsR.drawable.ms_cloud_upload)
    }
}

// ---- Setup (no mockup: same panels and controls as T23) ---------------------------------

@Composable
private fun SetupContent(viewModel: RouteRecordingViewModel, modifier: Modifier = Modifier) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val errors by viewModel.errors.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // The recording notification needs this on Android 13+. Recording works without it;
    // the notification is just hidden, so start either way.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { viewModel.start() }
    val onStart = {
        val needsAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsAsk) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.start()
    }

    TwoPanes(
        modifier = modifier,
        rightWidth = 420.dp,
        left = {
            OutlinedTextField(
                value = form.routeName,
                onValueChange = { v -> viewModel.updateForm { it.copy(routeName = v) } },
                label = { Text(stringResource(R.string.label_route_name)) },
                placeholder = { Text(stringResource(R.string.route_name_placeholder)) },
                isError = errors.routeName != null,
                supportingText = errors.routeName?.let { { Text(stringResource(it)) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            PanelLabel(stringResource(R.string.label_direction))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceTile(
                    text = stringResource(R.string.direction_am),
                    selected = form.direction == Direction.AM,
                    onClick = { viewModel.updateForm { it.copy(direction = Direction.AM) } },
                    icon = DsR.drawable.ms_school,
                    modifier = Modifier.weight(1f),
                )
                ChoiceTile(
                    text = stringResource(R.string.direction_pm),
                    selected = form.direction == Direction.PM,
                    onClick = { viewModel.updateForm { it.copy(direction = Direction.PM) } },
                    icon = DsR.drawable.ms_home,
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = form.recorderName,
                onValueChange = { v -> viewModel.updateForm { it.copy(recorderName = v) } },
                label = { Text(stringResource(R.string.label_tester)) },
                isError = errors.recorderName != null,
                supportingText = errors.recorderName?.let { { Text(stringResource(it)) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        right = {
            KioskIcon(DsR.drawable.ms_route, size = 40.dp, tint = BrandColors.BusYellow)
            Text(stringResource(R.string.route_setup_heading), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp)
            Text(stringResource(R.string.route_intro), fontSize = 16.sp, color = KioskTokens.Muted)
            message?.let { InlineNote(stringResource(it), StatusLevel.BAD) }
            Grow()
            KioskButton(
                stringResource(R.string.start_recording),
                onStart,
                Modifier.fillMaxWidth(),
                icon = DsR.drawable.ms_fiber_manual_record,
                style = KioskButtonStyle.GO,
                big = true,
            )
        },
    )
}

// ---- T23: recording -------------------------------------------------------------------

@Composable
private fun RecordingContent(state: RecorderState.Recording, viewModel: RouteRecordingViewModel, modifier: Modifier = Modifier) {
    KeepScreenOn()
    var confirmFinish by rememberSaveable { mutableStateOf(false) }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    val map: @Composable (Modifier) -> Unit = { m ->
        RouteSketch(
            shape = state.track,
            stops = state.stops.map { GeoPoint(it.lat, it.lng) },
            position = state.position,
            lineColor = BrandColors.Error,
            description = stringResource(R.string.route_sketch_description),
            modifier = m,
        ) {
            Row(
                Modifier
                    .padding(14.dp)
                    .background(BrandColors.Error, RoundedCornerShape(99.dp))
                    .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KioskIcon(DsR.drawable.ms_fiber_manual_record, size = 18.dp, tint = Color.White)
                Text(
                    stringResource(R.string.rec_pill, duration(now - state.startedAtEpochMillis)),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= TwoPaneMinWidth) {
            Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                map(Modifier.weight(1f).fillMaxHeight())
                FillScrollColumn(Modifier.width(320.dp).fillMaxHeight()) {
                    RecordingSide(state, viewModel, onFinish = { confirmFinish = true })
                }
            }
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                map(Modifier.fillMaxWidth().height(280.dp))
                RecordingSide(state, viewModel, onFinish = { confirmFinish = true })
            }
        }
    }

    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text(stringResource(R.string.confirm_finish_title)) },
            text = { Text(stringResource(R.string.confirm_finish_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    viewModel.finish()
                }) { Text(stringResource(R.string.confirm_finish_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmFinish = false }) { Text(stringResource(R.string.confirm_keep_recording)) }
            },
        )
    }
}

@Composable
private fun ColumnScope.RecordingSide(state: RecorderState.Recording, viewModel: RouteRecordingViewModel, onFinish: () -> Unit) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val markResult by viewModel.markResult.collectAsStateWithLifecycle()

    CountTile(state.stops.size.toString(), stringResource(R.string.metric_stops), DsR.drawable.ms_add_location_alt, Modifier.fillMaxWidth())
    CountTile(
        stringResource(R.string.km_short, state.distanceM / 1_000),
        stringResource(R.string.recorded_so_far),
        DsR.drawable.ms_route,
        Modifier.fillMaxWidth(),
    )
    state.stops.lastOrNull()?.let { stop ->
        Panel(Modifier.fillMaxWidth(), padding = 14.dp, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.last_stop), fontSize = 13.sp, color = KioskTokens.Muted)
            val name = stop.name.ifBlank { null }
            Text(
                if (name == null) stringResource(R.string.stop_default_name, stop.seq + 1) else stringResource(R.string.stop_named, stop.seq + 1, name),
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.stop_meta, clock.format(Instant.ofEpochMilli(stop.markedAtEpochMillis)), metres(stop.accuracyM)),
                fontSize = 13.sp,
                color = KioskTokens.Muted,
            )
        }
    }
    OutlinedTextField(
        value = form.stopName,
        onValueChange = { v -> viewModel.updateForm { it.copy(stopName = v) } },
        label = { Text(stringResource(R.string.label_stop_name)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
    markResult?.let { (result, count) ->
        when (result) {
            MarkStopResult.MARKED -> InlineNote(stringResource(R.string.stop_marked, count), StatusLevel.OK)
            MarkStopResult.NO_RECENT_FIX -> InlineNote(stringResource(R.string.no_recent_fix), StatusLevel.BAD)
            MarkStopResult.NOT_RECORDING -> Unit
        }
    }
    Grow()
    KioskButton(
        stringResource(R.string.mark_stop),
        viewModel::markStop,
        Modifier.fillMaxWidth(),
        icon = DsR.drawable.ms_add_location_alt,
        style = KioskButtonStyle.YELLOW,
        big = true,
    )
    KioskButton(stringResource(R.string.finish_recording), onFinish, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_stop_circle)
}

// ---- T24: finished --------------------------------------------------------------------

@Composable
private fun FinishedContent(
    state: RecorderState.Finished,
    syncStatus: String?,
    onRecordAnother: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = state.summary
    val uploaded = syncStatus == SyncStatus.SYNCED
    TwoPanes(
        modifier = modifier,
        rightWidth = 360.dp,
        leftAlignment = Alignment.CenterHorizontally,
        leftPanel = false,
        rightPanel = false,
        left = {
            // The big result card (.tap.ok): green when saved whole, amber when the ride was cut short.
            Panel(
                // Fills the pane on a tablet; wraps its content when stacked on a narrow screen.
                Modifier.fillMaxSize(),
                background = if (state.interrupted) BrandColors.Amber else BrandColors.TwendeGreen,
                padding = 28.dp,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) {
                val content = if (state.interrupted) BrandColors.NightNavy else Color.White
                KioskIcon(
                    when {
                        state.interrupted -> DsR.drawable.ms_warning
                        uploaded -> DsR.drawable.ms_cloud_done
                        else -> DsR.drawable.ms_save
                    },
                    size = 96.dp,
                    tint = content,
                )
                Text(
                    stringResource(
                        when {
                            state.interrupted -> R.string.route_interrupted_title
                            uploaded -> R.string.route_uploaded_title
                            else -> R.string.route_saved_title
                        },
                    ),
                    fontFamily = Poppins,
                    fontWeight = FontWeight.Bold,
                    fontSize = 40.sp,
                    lineHeight = 44.sp,
                    color = content,
                    textAlign = TextAlign.Center,
                )
                Text(
                    pluralStringResource(
                        R.plurals.route_done_figures,
                        state.stops.size,
                        state.stops.size,
                        s.lengthM / 1_000,
                        (state.durationMillis / 60_000).toInt(),
                    ),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = content,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(if (state.interrupted) R.string.recording_interrupted else R.string.route_draft_note),
                    fontSize = 17.sp,
                    color = content.copy(alpha = 0.95f),
                    textAlign = TextAlign.Center,
                )
                if (!uploaded) {
                    Text(stringResource(R.string.saved_note), fontSize = 15.sp, color = content.copy(alpha = 0.85f), textAlign = TextAlign.Center)
                }
            }
        },
        right = {
            RouteSketch(
                shape = s.simplified,
                stops = state.stops.map { GeoPoint(it.lat, it.lng) },
                description = stringResource(R.string.route_sketch_description),
                modifier = Modifier.fillMaxWidth().height(200.dp),
            )
            Panel(Modifier.fillMaxWidth(), padding = 14.dp, verticalArrangement = Arrangement.spacedBy(0.dp)) {
                KeyValueRow(stringResource(R.string.metric_under_target), percent(s.underTargetShare))
                KeyValueRow(stringResource(R.string.metric_p95), metres(s.accuracyP95M))
                KeyValueRow(stringResource(R.string.metric_offline), percent(s.offlineShare))
                KeyValueRow(
                    stringResource(R.string.metric_longest_offline),
                    s.longestOffline?.let {
                        val seconds = it.durationMillis / 1_000
                        stringResource(R.string.offline_stretch_value, seconds / 60, seconds % 60, it.distanceM)
                    } ?: stringResource(R.string.value_missing),
                )
                KeyValueRow(stringResource(R.string.metric_battery_used), batteryUsed(state.battery))
                KeyValueRow(
                    stringResource(R.string.metric_simplified_short),
                    stringResource(R.string.simplified_value, s.simplified.size, s.rawPoints),
                    divider = false,
                )
                val (verdict, level) = batteryVerdict(state.battery)
                InlineNote(verdict, level, modifier = Modifier.padding(top = 8.dp))
                Text(
                    stringResource(R.string.route_shape_note),
                    fontSize = 13.sp,
                    color = KioskTokens.Muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        rightFooter = {
            KioskButton(stringResource(R.string.record_another), onRecordAnother, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_route)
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
private fun duration(millis: Long): String {
    val total = (millis / 1_000).coerceAtLeast(0)
    return stringResource(R.string.duration_value, total / 3_600, (total % 3_600) / 60, total % 60)
}
