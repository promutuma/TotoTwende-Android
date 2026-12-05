package com.eelam.tototwende.feature.bus.results

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.NfcTestSessionEntity
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.database.RouteRecordingEntity
import com.eelam.tototwende.feature.bus.export.FieldTestExporter
import com.eelam.tototwende.feature.bus.gpstest.GpsTestRepository
import com.eelam.tototwende.feature.bus.nfctest.NfcTestRepository
import com.eelam.tototwende.feature.bus.route.RouteRecorder
import com.eelam.tototwende.feature.bus.sync.UploadReport
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import com.eelam.tototwende.feature.bus.sync.UploadSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SavedResults(
    val gpsTests: List<GpsAccuracyTestEntity>,
    val nfcSessions: List<NfcTestSessionEntity>,
    val routeRecordings: List<RouteRecordingEntity>,
)

data class UploadUiState(
    val pending: Int = 0,
    val configured: Boolean = false,
    val running: Boolean = false,
    val lastReport: UploadReport? = null,
)

sealed interface ExportEvent {
    data class Share(val intent: Intent) : ExportEvent

    data object Nothing : ExportEvent

    data object Failed : ExportEvent
}

@HiltViewModel
class ResultsViewModel @Inject constructor(
    gpsRepository: GpsTestRepository,
    nfcRepository: NfcTestRepository,
    routeRecorder: RouteRecorder,
    gpsDao: GpsTestDao,
    nfcDao: NfcTestDao,
    routeDao: RouteRecordingDao,
    settings: UploadSettings,
    private val scheduler: UploadScheduler,
    private val exporter: FieldTestExporter,
) : ViewModel() {
    /** null while loading. */
    val results: StateFlow<SavedResults?> =
        combine(gpsRepository.tests, nfcRepository.sessions, routeRecorder.recordings, ::SavedResults)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val pending: Flow<Int> = combine(
        gpsDao.observePendingCount(),
        nfcDao.observePendingCount(),
        routeDao.observePendingCount(),
    ) { a, b, c -> a + b + c }

    val upload: StateFlow<UploadUiState> = combine(
        pending,
        settings.target,
        scheduler.running,
        settings.lastReport,
    ) { pending, target, running, report -> UploadUiState(pending, target != null, running, report) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UploadUiState())

    private val _exporting = MutableStateFlow(false)
    val exporting: StateFlow<Boolean> = _exporting.asStateFlow()

    private val _exportEvents = Channel<ExportEvent>(Channel.BUFFERED)
    val exportEvents: Flow<ExportEvent> = _exportEvents.receiveAsFlow()

    fun uploadNow() = scheduler.requestUpload()

    fun export() {
        if (_exporting.value) return
        _exporting.value = true
        viewModelScope.launch {
            val event = try {
                val (_, intent) = exporter.export()
                if (intent == null) ExportEvent.Nothing else ExportEvent.Share(intent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ExportEvent.Failed
            }
            _exporting.value = false
            _exportEvents.send(event)
        }
    }
}
