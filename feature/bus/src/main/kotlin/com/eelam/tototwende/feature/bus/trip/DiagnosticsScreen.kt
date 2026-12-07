package com.eelam.tototwende.feature.bus.trip

import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.platform.LocalContext
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.feature.bus.kiosk.KioskState
import com.eelam.tototwende.feature.bus.kiosk.BusKiosk
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.database.bus.BusTapEntity
import com.eelam.tototwende.core.database.bus.BusTripEntity
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.sync.BusSyncer
import com.eelam.tototwende.feature.bus.sync.SyncOutcome
import com.eelam.tototwende.feature.bus.sync.SyncState
import com.eelam.tototwende.core.designsystem.KeyValueRow
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.eelam.tototwende.core.designsystem.R as DsR

data class DiagnosticsState(
    val pendingTaps: Int = 0,
    val pendingPings: Int = 0,
    val pendingStarts: Int = 0,
    val pendingEnds: Int = 0,
    val pendingEvents: Int = 0,
    val rejected: List<BusTapEntity> = emptyList(),
    val trips: List<BusTripEntity> = emptyList(),
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    databases: BusDatabaseProvider,
    private val syncer: BusSyncer,
    session: BusSession,
    val appInfo: AppInfo,
) : ViewModel() {
    private val db = databases.db
    val deviceId: String? = session.enrolment.value?.deviceId
    val lastConfigAt = session.lastConfigAt

    val state: StateFlow<DiagnosticsState> = combine(
        combine(db.taps().observePending(), db.pings().observePending(), db.tripEvents().observePending()) { t, p, e -> Triple(t, p, e) },
        db.trips().observePendingStarts(),
        db.trips().observePendingEnds(),
        db.taps().observeRejected(),
        db.trips().observeRecent(10),
    ) { (taps, pings, events), starts, ends, rejected, trips ->
        DiagnosticsState(taps, pings, starts, ends, events, rejected, trips)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiagnosticsState())

    val sync: StateFlow<SyncState> = syncer.state

    fun syncNow() {
        viewModelScope.launch { syncer.run() }
    }
}

/**
 * Diagnostics (notes 07 §2.2, §2.6): the upload queue, refused events (kept, never
 * retried) and recent trips. No children's names or card data (no PII in exports).
 */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit, viewModel: DiagnosticsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sync by viewModel.sync.collectAsStateWithLifecycle()
    val configAt by viewModel.lastConfigAt.collectAsStateWithLifecycle()
    KioskScaffold(topBar = { BusTopBar(stringResource(R.string.bus_home_diagnostics), onBack = onBack) }) {
        TwoPanes(
            modifier = Modifier.weight(1f),
            left = {
                PanelLabel(stringResource(R.string.diag_queue))
                KeyValueRow(stringResource(R.string.diag_trip_starts), state.pendingStarts.toString())
                KeyValueRow(stringResource(R.string.diag_taps), state.pendingTaps.toString())
                KeyValueRow(stringResource(R.string.diag_pings), state.pendingPings.toString())
                KeyValueRow(stringResource(R.string.diag_trip_ends), state.pendingEnds.toString())
                KeyValueRow(stringResource(R.string.diag_events), state.pendingEvents.toString())
                Text(stringResource(R.string.diag_events_note), fontSize = 14.sp, color = KioskTokens.Muted)
                PanelLabel(stringResource(R.string.diag_sync))
                KeyValueRow(stringResource(R.string.diag_last_sync), sync.lastRunAt?.let(::timeText) ?: "–")
                KeyValueRow(stringResource(R.string.diag_last_outcome), sync.lastOutcome?.let { outcomeText(it) } ?: "–", divider = sync.detail != null)
                sync.detail?.let { KeyValueRow(stringResource(R.string.diag_detail), it, divider = false) }
                KioskButton(
                    stringResource(R.string.diag_sync_now),
                    viewModel::syncNow,
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_sync,
                    style = KioskButtonStyle.GO,
                )
            },
            right = {
                PanelLabel(stringResource(R.string.diag_device))
                KeyValueRow(stringResource(R.string.diag_device_id), viewModel.deviceId?.take(8) ?: "–")
                KeyValueRow(stringResource(R.string.diag_app_version), viewModel.appInfo.versionName)
                KeyValueRow(stringResource(R.string.diag_config_at), configAt?.let(::timeText) ?: "–")
                KioskStatus()
                PanelLabel(stringResource(R.string.diag_recent_trips))
                state.trips.forEach {
                    KeyValueRow(
                        "${timeText(it.startedAt)} · ${it.routeName}",
                        listOfNotNull(it.startStatus, it.endStatus, it.syncError).joinToString(" / "),
                    )
                }
                PanelLabel(stringResource(R.string.diag_rejected, state.rejected.size))
                state.rejected.take(20).forEach {
                    KeyValueRow(timeText(it.deviceTime), "${it.localResult} → ${it.rejectReason ?: it.serverResult ?: "?"}")
                }
            },
        )
    }
}

@Composable
private fun outcomeText(outcome: SyncOutcome) = stringResource(
    when (outcome) {
        SyncOutcome.DONE -> R.string.sync_done
        SyncOutcome.RETRY -> R.string.sync_retry
        SyncOutcome.NOT_ENROLLED -> R.string.problem_not_enrolled
        SyncOutcome.REVOKED -> R.string.problem_not_enrolled
    },
)

/** Tablet lock and restart-after-reboot (notes 07 §2.1.3), refreshed on every resume. */
@Composable
private fun KioskStatus() {
    val context = LocalContext.current
    var lock by remember { mutableStateOf(KioskState.OFF) }
    var policy by remember { mutableStateOf(false) }
    var home by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        lock = BusKiosk.state(context)
        policy = BusKiosk.policyAllowsLock(context)
        home = BusKiosk.isDefaultHome(context)
        onPauseOrDispose { }
    }
    PanelLabel(stringResource(R.string.diag_kiosk))
    when (lock) {
        KioskState.LOCKED -> InlineNote(stringResource(R.string.diag_kiosk_locked), StatusLevel.OK)
        KioskState.PINNED -> InlineNote(stringResource(R.string.diag_kiosk_pinned), StatusLevel.WARN)
        KioskState.OFF -> InlineNote(stringResource(R.string.diag_kiosk_off), StatusLevel.BAD)
    }
    when {
        policy -> InlineNote(stringResource(R.string.diag_restart_policy), StatusLevel.OK)
        home -> InlineNote(stringResource(R.string.diag_restart_home), StatusLevel.OK)
        else -> {
            InlineNote(stringResource(R.string.diag_restart_no), StatusLevel.WARN)
            // Only reachable while the tablet is not locked: Lock Task and pinning block Settings.
            if (lock == KioskState.OFF) {
                KioskButton(
                    stringResource(R.string.diag_choose_home),
                    { runCatching { context.startActivity(BusKiosk.homeSettingsIntent()) } },
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_home,
                )
            }
        }
    }
}
