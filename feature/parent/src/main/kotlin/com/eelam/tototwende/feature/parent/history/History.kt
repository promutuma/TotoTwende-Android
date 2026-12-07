package com.eelam.tototwende.feature.parent.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.Child
import com.eelam.tototwende.core.network.ConsentRequest
import com.eelam.tototwende.core.network.HistoryEntry
import com.eelam.tototwende.feature.parent.R
import com.eelam.tototwende.feature.parent.data.ChildrenRepository
import com.eelam.tototwende.feature.parent.home.stateText
import com.eelam.tototwende.feature.parent.session.ParentSession
import com.eelam.tototwende.feature.parent.ui.ErrorNote
import com.eelam.tototwende.feature.parent.ui.ParentScaffold
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import com.eelam.tototwende.core.designsystem.R as DsR

data class HistoryUiState(
    val child: Child? = null,
    val entries: List<HistoryEntry> = emptyList(),
    val days: Int = 7,
    val cursor: String? = null,
    val loading: Boolean = true,
    val error: Boolean = false,
    val withdrawn: Boolean = false,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val session: ParentSession,
    private val children: ChildrenRepository,
    savedState: SavedStateHandle,
) : ViewModel() {
    private val studentId: String = checkNotNull(savedState[ARG_STUDENT])

    private val _state = MutableStateFlow(HistoryUiState(child = children.snapshot.value?.children?.firstOrNull { it.studentId == studentId }))
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    init {
        load(reset = true)
    }

    fun load(reset: Boolean = false) {
        val cursor = if (reset) null else _state.value.cursor
        _state.update { it.copy(loading = true, error = false) }
        viewModelScope.launch {
            when (val result = session.call { history(studentId, days = 30, cursor = cursor, limit = 50) }) {
                is ApiResult.Ok -> _state.update {
                    it.copy(
                        loading = false,
                        entries = if (reset) result.body.data else it.entries + result.body.data,
                        days = result.body.days,
                        cursor = result.body.nextCursor,
                    )
                }
                else -> _state.update { it.copy(loading = false, error = true) }
            }
        }
    }

    /** Withdraw consent: alerts stop and the child is no longer tracked for this guardian. */
    fun withdraw() {
        viewModelScope.launch {
            val result = session.call { consent(studentId, ConsentRequest(accept = false)) }
            if (result is ApiResult.Ok) {
                children.refresh()
                _state.update { it.copy(withdrawn = true) }
            } else {
                _state.update { it.copy(error = true) }
            }
        }
    }

    companion object {
        const val ARG_STUDENT = "studentId"
    }
}

/**
 * History (notes 07 §3.1, mockup P11): the child's trips, board and alight times, manual
 * marks labelled. No map trails in the MVP (data minimisation).
 */
@Composable
fun HistoryScreen(onBack: () -> Unit, viewModel: HistoryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var askWithdraw by rememberSaveable { mutableStateOf(false) }
    if (state.withdrawn) {
        onBack()
        return
    }
    ParentScaffold(title = state.child?.firstName ?: stringResource(R.string.history_title), onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    pluralStringResource(R.plurals.history_days, state.days, state.days),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.error) item { ErrorNote(stringResource(R.string.error_offline)) }
            if (!state.loading && state.entries.isEmpty() && !state.error) {
                item { Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyLarge) }
            }
            items(state.entries, key = { it.tripId }) { entry -> TripCard(entry) }
            if (state.loading) item { CircularProgressIndicator() }
            if (state.cursor != null && !state.loading) {
                item { OutlinedButton(onClick = { viewModel.load() }) { Text(stringResource(R.string.history_more)) } }
            }
            if (state.child?.consentStatus == Child.CONSENT_ACTIVE) {
                item {
                    TextButton(onClick = { askWithdraw = true }) { Text(stringResource(R.string.history_turn_off_alerts)) }
                }
            }
        }
    }
    if (askWithdraw) {
        AlertDialog(
            onDismissRequest = { askWithdraw = false },
            title = { Text(stringResource(R.string.withdraw_title, state.child?.firstName.orEmpty())) },
            text = { Text(stringResource(R.string.withdraw_body)) },
            confirmButton = {
                TextButton(onClick = {
                    askWithdraw = false
                    viewModel.withdraw()
                }) { Text(stringResource(R.string.withdraw_confirm)) }
            },
            dismissButton = { TextButton(onClick = { askWithdraw = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun TripCard(entry: HistoryEntry) {
    val zone = ZoneId.of("Africa/Nairobi")
    val time = DateTimeFormatter.ofPattern("HH:mm")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val date = runCatching { LocalDate.parse(entry.date).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault(entry.date)
            Text(
                "$date · ${stringResource(if (entry.direction == "am") R.string.morning else R.string.afternoon)}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(stateText(entry.state), style = MaterialTheme.typography.bodyMedium)
            entry.taps.forEach { tap ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        painterResource(if (tap.kind == "board") DsR.drawable.ms_directions_bus else DsR.drawable.ms_check_circle),
                        contentDescription = null,
                        tint = BrandColors.TwendeGreen,
                    )
                    val at = runCatching { Instant.parse(tap.at).atZone(zone).format(time) }.getOrDefault(tap.at)
                    Text(
                        stringResource(if (tap.kind == "board") R.string.history_boarded_at else R.string.history_alighted_at, at) +
                            (if (tap.source == "manual") " · " + stringResource(R.string.history_manual) else "") +
                            (if (tap.delayed) " · " + stringResource(R.string.history_delayed) else ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
