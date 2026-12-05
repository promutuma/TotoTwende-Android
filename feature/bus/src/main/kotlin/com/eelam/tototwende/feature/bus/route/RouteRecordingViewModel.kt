package com.eelam.tototwende.feature.bus.route

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.feature.bus.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RouteForm(
    val routeName: String = "",
    val direction: Direction = Direction.AM,
    val recorderName: String = "",
    val stopName: String = "",
)

data class RouteFormErrors(
    @StringRes val routeName: Int? = null,
    @StringRes val recorderName: Int? = null,
) {
    val isEmpty get() = routeName == null && recorderName == null
}

@HiltViewModel
class RouteRecordingViewModel @Inject constructor(
    private val recorder: RouteRecorder,
    private val locationSource: LocationSource,
) : ViewModel() {

    val recorderState: StateFlow<RecorderState> = recorder.state

    /** Upload status (SyncStatus) of the recording just finished; null until it is saved. */
    val finishedSyncStatus: StateFlow<String?> = combine(recorder.state, recorder.recordings) { state, recordings ->
        (state as? RecorderState.Finished)?.let { finished ->
            recordings.firstOrNull { it.clientEventId == finished.recordingId }?.syncStatus
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _form = MutableStateFlow(RouteForm())
    val form: StateFlow<RouteForm> = _form.asStateFlow()

    private val _errors = MutableStateFlow(RouteFormErrors())
    val errors: StateFlow<RouteFormErrors> = _errors.asStateFlow()

    /** Setup problems (permission, location off). */
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    /** Outcome of the latest "Mark stop" press, shown under the button. */
    private val _markResult = MutableStateFlow<Pair<MarkStopResult, Int>?>(null)
    val markResult: StateFlow<Pair<MarkStopResult, Int>?> = _markResult.asStateFlow()

    fun updateForm(transform: (RouteForm) -> RouteForm) {
        _form.value = transform(_form.value)
    }

    fun start() {
        val f = _form.value
        val errors = RouteFormErrors(
            routeName = if (f.routeName.isBlank()) R.string.error_required else null,
            recorderName = if (f.recorderName.isBlank()) R.string.error_required else null,
        )
        _errors.value = errors
        if (!errors.isEmpty) return
        _message.value = when {
            !locationSource.hasPermission() -> R.string.error_permission
            !locationSource.isLocationEnabled() -> R.string.error_location_off
            else -> null
        }
        if (_message.value != null) return
        _markResult.value = null
        recorder.start(f.routeName.trim(), f.direction, f.recorderName.trim())
    }

    fun markStop() {
        viewModelScope.launch {
            val result = recorder.markStop(_form.value.stopName)
            val count = (recorder.state.value as? RecorderState.Recording)?.stops?.size ?: 0
            _markResult.value = result to count
            if (result == MarkStopResult.MARKED) _form.value = _form.value.copy(stopName = "")
        }
    }

    fun finish() = recorder.stop()

    fun recordAnother() {
        recorder.acknowledge()
        _form.value = _form.value.copy(routeName = "", stopName = "")
        _markResult.value = null
    }

    fun done() = recorder.acknowledge()
}
