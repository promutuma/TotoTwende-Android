package com.eelam.tototwende.feature.bus.results

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.NfcTestSessionEntity
import com.eelam.tototwende.core.database.RecordingStatus
import com.eelam.tototwende.core.database.RouteRecordingEntity
import com.eelam.tototwende.core.database.SyncStatus
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KeyValueRow
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.core.designsystem.PillTone
import com.eelam.tototwende.core.designsystem.StatPill
import com.eelam.tototwende.core.designsystem.StatusCircle
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.designsystem.textColor
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.gpstest.metres
import com.eelam.tototwende.feature.bus.nfctest.millis
import com.eelam.tototwende.feature.bus.nfctest.percent
import com.eelam.tototwende.feature.bus.route.batteryDrain
import com.eelam.tototwende.feature.bus.route.batteryUsed
import com.eelam.tototwende.feature.bus.route.batteryVerdict
import com.eelam.tototwende.feature.bus.sync.UploadProblem
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.eelam.tototwende.core.designsystem.R as DsR

/** Storage is UTC; display is Africa/Nairobi (notes §14.5). */
private val displayTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
    .withZone(ZoneId.of("Africa/Nairobi"))

/**
 * Saved test results, upload and export. Laid out like mockup T27 (Diagnostics): the
 * records on the left, upload state and actions on the right.
 */
@Composable
fun ResultsScreen(
    onBack: () -> Unit,
    onOpenUploadSettings: () -> Unit,
    viewModel: ResultsViewModel = hiltViewModel(),
) {
    val results by viewModel.results.collectAsStateWithLifecycle()
    val upload by viewModel.upload.collectAsStateWithLifecycle()
    val exporting by viewModel.exporting.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var exportMessage by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.exportEvents.collect { event ->
            exportMessage = when (event) {
                is ExportEvent.Share -> {
                    context.startActivity(event.intent)
                    null
                }
                ExportEvent.Nothing -> R.string.export_nothing
                ExportEvent.Failed -> R.string.export_failed
            }
        }
    }

    KioskScaffold(
        topBar = {
            BusTopBar(stringResource(R.string.results_title), onBack) {
                when {
                    upload.running -> StatPill(stringResource(R.string.upload_running), DsR.drawable.ms_sync)
                    upload.pending == 0 -> StatPill(stringResource(R.string.pill_all_uploaded), DsR.drawable.ms_cloud_done, tone = PillTone.OK)
                    else -> StatPill(
                        pluralStringResource(R.plurals.pill_waiting_count, upload.pending, upload.pending),
                        DsR.drawable.ms_cloud_upload,
                        tone = PillTone.WARN,
                    )
                }
            }
        },
    ) {
        val data = results
        TwoPanes(
            modifier = Modifier.weight(1f),
            rightWidth = 360.dp,
            left = {
                if (data == null) return@TwoPanes
                Section(R.string.results_gps_section, DsR.drawable.ms_my_location, data.gpsTests.isEmpty())
                data.gpsTests.forEach { GpsResultRow(it) }
                Section(R.string.results_route_section, DsR.drawable.ms_route, data.routeRecordings.isEmpty())
                data.routeRecordings.forEach { RouteResultRow(it) }
                Section(R.string.results_nfc_section, DsR.drawable.ms_contactless, data.nfcSessions.isEmpty())
                data.nfcSessions.forEach { NfcResultRow(it) }
            },
            right = {
                UploadSide(
                    state = upload,
                    rejected = data?.let { d ->
                        d.gpsTests.count { it.syncStatus == SyncStatus.REJECTED } +
                            d.nfcSessions.count { it.syncStatus == SyncStatus.REJECTED } +
                            d.routeRecordings.count { it.syncStatus == SyncStatus.REJECTED }
                    } ?: 0,
                    exporting = exporting,
                    exportMessage = exportMessage,
                    onUploadNow = viewModel::uploadNow,
                    onExport = {
                        exportMessage = null
                        viewModel.export()
                    },
                    onOpenSettings = onOpenUploadSettings,
                )
            },
        )
    }
}

@Composable
private fun Section(titleRes: Int, @DrawableRes icon: Int, empty: Boolean) {
    Row(
        Modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KioskIcon(icon, size = 20.dp, tint = KioskTokens.Muted)
        PanelLabel(stringResource(titleRes))
    }
    if (empty) Text(stringResource(R.string.results_empty), fontSize = 16.sp, color = KioskTokens.Faint)
}

/**
 * One saved result (.crow): pass/fail circle (or a neutral icon), title, details, and its
 * upload state. Rejected records get the red outline.
 */
@Composable
private fun ResultRow(
    title: String,
    level: StatusLevel?,
    subtitle: String,
    lines: List<String>,
    /** null hides the upload line (e.g. a recording still in progress). */
    syncStatus: String?,
    syncError: String? = null,
    @DrawableRes neutralIcon: Int = DsR.drawable.ms_route,
) {
    val rejected = syncStatus == SyncStatus.REJECTED
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (rejected) Color(0x2EE5484D) else Color(0x0FFFFFFF))
            .then(if (rejected) Modifier.border(2.dp, BrandColors.Error, shape) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (level != null) {
            StatusCircle(level)
        } else {
            StatusCircle(StatusLevel.UNKNOWN, icon = neutralIcon)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (level != null) {
                    Text(
                        stringResource(if (level == StatusLevel.OK) R.string.verdict_pass else R.string.verdict_fail),
                        color = level.textColor(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                }
            }
            Text(subtitle, fontSize = 14.sp, color = KioskTokens.Muted)
            lines.forEach { Text(it, fontSize = 15.sp) }
            if (syncStatus != null) {
                val (text, icon, color) = when (syncStatus) {
                    SyncStatus.SYNCED -> Triple(stringResource(R.string.results_uploaded), DsR.drawable.ms_cloud_done, StatusLevel.OK.textColor())
                    SyncStatus.REJECTED -> Triple(
                        stringResource(R.string.results_rejected, syncError ?: stringResource(R.string.value_missing)),
                        DsR.drawable.ms_cloud_off,
                        StatusLevel.BAD.textColor(),
                    )
                    else -> Triple(stringResource(R.string.results_not_uploaded), DsR.drawable.ms_cloud_upload, KioskTokens.Muted)
                }
                Row(
                    Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KioskIcon(icon, size = 16.dp, tint = color)
                    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
                }
            }
        }
    }
}

@Composable
private fun GpsResultRow(test: GpsAccuracyTestEntity) {
    val lines = buildList {
        add("p95 ${metres(test.accuracyP95M)} · ${stringResource(R.string.metric_samples)}: ${test.samples}")
        if (test.referenceLat != null) add("CEP95 ${metres(test.cep95M)}")
    }
    ResultRow(
        title = test.locationLabel,
        level = if (test.result == "pass") StatusLevel.OK else StatusLevel.BAD,
        subtitle = "${displayTime.format(Instant.ofEpochMilli(test.runAtEpochMillis))} · ${test.testerName}",
        lines = lines,
        syncStatus = test.syncStatus,
        syncError = test.syncError,
    )
}

@Composable
private fun NfcResultRow(session: NfcTestSessionEntity) {
    val lines = buildList {
        add(
            "${stringResource(R.string.metric_attempts)}: ${session.attempts} · " +
                "${stringResource(R.string.metric_first_tap_success)}: ${percent(session.successRate)}",
        )
        add("${stringResource(R.string.metric_read_p95)}: ${millis(session.readP95Millis)}")
        if (session.conditions.isNotBlank()) add(session.conditions)
    }
    ResultRow(
        title = session.cardLabel,
        level = if (session.result == "pass") StatusLevel.OK else StatusLevel.BAD,
        subtitle = "${displayTime.format(Instant.ofEpochMilli(session.startedAtEpochMillis))} · ${session.testerName}",
        lines = lines,
        syncStatus = session.syncStatus,
        syncError = session.syncError,
    )
}

@Composable
private fun RouteResultRow(recording: RouteRecordingEntity) {
    val direction = stringResource(if (recording.direction == "am") R.string.direction_am else R.string.direction_pm)
    val lines = buildList {
        add(
            when (recording.status) {
                RecordingStatus.RECORDING -> stringResource(R.string.status_recording)
                RecordingStatus.INTERRUPTED -> stringResource(R.string.status_interrupted)
                else -> stringResource(R.string.recording_finished)
            },
        )
        val figures = listOfNotNull(
            recording.lengthM?.let { stringResource(R.string.km_value, it / 1_000) },
            recording.underTargetShare?.let { "${stringResource(R.string.metric_under_target_short)} ${percent(it)}" },
            recording.offlineShare?.let { "${stringResource(R.string.metric_offline_short)} ${percent(it)}" },
        )
        if (figures.isNotEmpty()) add(figures.joinToString(" · "))
        if (recording.status != RecordingStatus.RECORDING) {
            val battery = recording.batteryDrain()
            add("${stringResource(R.string.metric_battery_used)}: ${batteryUsed(battery)}")
            add(batteryVerdict(battery).first)
        }
    }
    ResultRow(
        title = "${recording.routeName} · $direction",
        level = null,
        subtitle = "${displayTime.format(Instant.ofEpochMilli(recording.startedAtEpochMillis))} · ${recording.recorderName}",
        lines = lines,
        syncStatus = if (recording.status == RecordingStatus.RECORDING) null else recording.syncStatus,
        syncError = recording.syncError,
    )
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.UploadSide(
    state: UploadUiState,
    rejected: Int,
    exporting: Boolean,
    exportMessage: Int?,
    onUploadNow: () -> Unit,
    onExport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column {
        KeyValueRow(
            stringResource(R.string.kv_waiting),
            pluralStringResource(R.plurals.records_count, state.pending, state.pending),
            valueColor = if (state.pending == 0) StatusLevel.OK.textColor() else StatusLevel.WARN.textColor(),
        )
        KeyValueRow(
            stringResource(R.string.kv_rejected),
            rejected.toString(),
            valueColor = if (rejected == 0) Color.White else StatusLevel.BAD.textColor(),
        )
        KeyValueRow(
            stringResource(R.string.kv_server),
            stringResource(if (state.configured) R.string.kv_server_set else R.string.kv_server_not_set),
            valueColor = if (state.configured) StatusLevel.OK.textColor() else StatusLevel.WARN.textColor(),
        )
        val report = state.lastReport
        KeyValueRow(
            stringResource(R.string.kv_last_attempt),
            report?.let { displayTime.format(Instant.ofEpochMilli(it.atEpochMillis)) } ?: stringResource(R.string.value_missing),
            divider = false,
        )
    }
    val report = state.lastReport
    when {
        state.running -> InlineNote(stringResource(R.string.upload_running), null, icon = DsR.drawable.ms_sync)
        !state.configured && report?.problem == UploadProblem.REVOKED ->
            InlineNote(stringResource(R.string.problem_revoked), StatusLevel.BAD)
        !state.configured -> InlineNote(stringResource(R.string.problem_not_configured), StatusLevel.WARN)
        report != null -> {
            InlineNote(stringResource(R.string.upload_counts, report.uploaded, report.rejected), null, icon = DsR.drawable.ms_cloud_upload)
            val detail = report.detail ?: stringResource(R.string.value_missing)
            when (report.problem) {
                UploadProblem.UNAUTHORIZED -> InlineNote(stringResource(R.string.problem_unauthorized, detail), StatusLevel.BAD)
                UploadProblem.REVOKED -> InlineNote(stringResource(R.string.problem_revoked), StatusLevel.BAD)
                UploadProblem.ENDPOINT_MISSING -> InlineNote(stringResource(R.string.problem_endpoint_missing, detail), StatusLevel.WARN)
                UploadProblem.UNREACHABLE -> InlineNote(stringResource(R.string.problem_unreachable, detail), StatusLevel.WARN)
                UploadProblem.NOT_CONFIGURED, null -> Unit
            }
        }
    }
    KioskButton(
        stringResource(R.string.upload_now),
        onUploadNow,
        Modifier.fillMaxWidth(),
        icon = DsR.drawable.ms_sync,
        style = KioskButtonStyle.GO,
        enabled = state.configured && state.pending > 0 && !state.running,
    )
    KioskButton(
        stringResource(R.string.export_all),
        onExport,
        Modifier.fillMaxWidth(),
        icon = DsR.drawable.ms_download,
        style = KioskButtonStyle.YELLOW,
        enabled = !exporting,
    )
    exportMessage?.let { InlineNote(stringResource(it), StatusLevel.WARN) }
    Text(stringResource(R.string.export_contains), fontSize = 14.sp, color = KioskTokens.Muted)
    Grow()
    KioskButton(stringResource(R.string.upload_settings), onOpenSettings, Modifier.fillMaxWidth(), icon = DsR.drawable.ms_dns)
}
