package com.eelam.tototwende.feature.bus.trip

import com.eelam.tototwende.feature.bus.ui.KeepScreenOn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatusCircle
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import com.eelam.tototwende.core.designsystem.R as DsR

/**
 * Manifest (notes 07 §2.2, mockup T9): every expected rider with their state. Manual
 * mark for a forgotten card when the school allows it, never while moving (N8).
 */
@Composable
fun ManifestScreen(onBack: () -> Unit, viewModel: TripViewModel = hiltViewModel()) {
    KeepScreenOn()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    KioskScaffold(topBar = { BusTopBar(stringResource(R.string.trip_manifest), onBack = onBack) }) {
        if (state.moving) InlineNote(stringResource(R.string.trip_moving), StatusLevel.WARN, Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.manifest_counts, state.expected, state.onBus, state.droppedOff),
            color = KioskTokens.Muted,
            fontSize = 16.sp,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.manifest, key = { it.student.id }) { row ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    StatusCircle(
                        when (row.state) {
                            RiderState.ON_BUS -> StatusLevel.OK
                            RiderState.DROPPED_OFF -> StatusLevel.OK
                            RiderState.EXPECTED -> StatusLevel.UNKNOWN
                        },
                        icon = when (row.state) {
                            RiderState.ON_BUS -> DsR.drawable.ms_directions_bus
                            RiderState.DROPPED_OFF -> DsR.drawable.ms_check_circle
                            RiderState.EXPECTED -> DsR.drawable.ms_hourglass_top
                        },
                    )
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text("${row.student.firstName} ${row.student.lastInitial}.", fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
                        Text(
                            listOfNotNull(row.stopName, stringResource(stateLabel(row.state))).joinToString(" · "),
                            color = KioskTokens.Muted,
                            fontSize = 15.sp,
                        )
                    }
                    if (state.manualAllowed) {
                        KioskButton(
                            stringResource(R.string.manifest_mark),
                            { confirm = row.student.id },
                            enabled = !state.moving,
                            icon = DsR.drawable.ms_touch_app,
                        )
                    }
                }
            }
        }
    }
    confirm?.let { id ->
        val row = state.manifest.firstOrNull { it.student.id == id }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.manifest_mark_title, row?.student?.firstName.orEmpty())) },
            text = { Text(stringResource(R.string.manifest_mark_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.manualMark(id)
                    confirm = null
                }) { Text(stringResource(R.string.manifest_mark_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun stateLabel(state: RiderState) = when (state) {
    RiderState.EXPECTED -> R.string.rider_expected
    RiderState.ON_BUS -> R.string.rider_on_bus
    RiderState.DROPPED_OFF -> R.string.rider_dropped
}

/**
 * End of trip (notes 07 §2.2, mockup T10): the riders still marked on the bus. The
 * handler walks the bus and ticks "I have checked every seat". Anyone left is sent to the
 * school as unresolved (a high-priority alert, S3).
 */
@Composable
fun EndTripScreen(onBack: () -> Unit, onEnded: () -> Unit, viewModel: TripViewModel = hiltViewModel()) {
    KeepScreenOn()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var checked by rememberSaveable { mutableStateOf(false) }
    var ending by rememberSaveable { mutableStateOf(false) }
    val left = state.manifest.filter { it.state == RiderState.ON_BUS }
    KioskScaffold(topBar = { BusTopBar(stringResource(R.string.end_title), onBack = onBack) }) {
        TwoPanes(
            modifier = Modifier.weight(1f),
            left = {
                PanelLabel(pluralStringResource(R.plurals.end_still_on_bus, left.size, left.size))
                if (left.isEmpty()) {
                    InlineNote(stringResource(R.string.end_all_off), StatusLevel.OK)
                } else {
                    left.forEach {
                        Text("${it.student.firstName} ${it.student.lastInitial}. · ${it.stopName.orEmpty()}", fontSize = 22.sp, fontFamily = Poppins)
                    }
                    InlineNote(stringResource(R.string.end_unresolved_note), StatusLevel.WARN)
                }
            },
            right = {
                Text(stringResource(R.string.end_walk_title), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Text(stringResource(R.string.end_walk_body), color = KioskTokens.Muted, fontSize = 17.sp)
                // The whole row is the touch target (kiosk, gloves, moving bus).
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = KioskTokens.MinTouch)
                        .toggleable(value = checked, role = Role.Checkbox, onValueChange = { checked = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(stringResource(R.string.end_checked_every_seat), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
                if (state.moving) InlineNote(stringResource(R.string.trip_moving), StatusLevel.WARN)
                Grow()
                KioskButton(
                    stringResource(if (ending) R.string.end_running else R.string.end_submit),
                    {
                        ending = true
                        viewModel.endTrip(checked, onEnded)
                    },
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_stop_circle,
                    style = KioskButtonStyle.YELLOW,
                    enabled = checked && !state.moving && !ending,
                    big = true,
                )
            },
        )
    }
}
