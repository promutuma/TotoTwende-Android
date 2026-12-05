package com.eelam.tototwende.feature.bus.gpstest

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.core.model.GeoPoint
import com.eelam.tototwende.core.model.GpsAccuracy
import com.eelam.tototwende.core.model.GpsAccuracySummary
import com.eelam.tototwende.core.model.GpsTestConfig
import com.eelam.tototwende.core.model.LocationFix
import com.eelam.tototwende.feature.bus.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class GpsTestForm(
    val locationLabel: String = "",
    val testerName: String = "",
    val referenceLat: String = "",
    val referenceLng: String = "",
)

data class GpsTestFormErrors(
    @StringRes val locationLabel: Int? = null,
    @StringRes val testerName: Int? = null,
    @StringRes val referenceLat: Int? = null,
    @StringRes val referenceLng: Int? = null,
) {
    val isEmpty get() = listOf(locationLabel, testerName, referenceLat, referenceLng).all { it == null }
}

sealed interface GpsTestUiState {
    data class Setup(
        val form: GpsTestForm = GpsTestForm(),
        val errors: GpsTestFormErrors = GpsTestFormErrors(),
        @StringRes val message: Int? = null,
    ) : GpsTestUiState

    data class Running(
        val elapsedMillis: Long,
        val durationMillis: Long,
        val currentAccuracyM: Double?,
        val hasReference: Boolean,
        val summary: GpsAccuracySummary,
        val locationLabel: String = "",
        /** Latest reported accuracies, oldest first, for the live chart (mockup T21). */
        val recentAccuracies: List<Double> = emptyList(),
    ) : GpsTestUiState

    data class Finished(
        val locationLabel: String,
        val hasReference: Boolean,
        val thresholdM: Double,
        val summary: GpsAccuracySummary,
        val saved: Boolean,
        /** client_event_id of the saved test, to show its upload status; null if not saved. */
        val savedId: String? = null,
    ) : GpsTestUiState
}

@HiltViewModel
class GpsTestViewModel @Inject constructor(
    private val locationSource: LocationSource,
    private val repository: GpsTestRepository,
) : ViewModel() {

    private val config = GpsTestConfig()
    val durationSeconds: Int get() = config.durationSeconds

    private var form = GpsTestForm()
    private var job: Job? = null

    private val _state = MutableStateFlow<GpsTestUiState>(GpsTestUiState.Setup())
    val state: StateFlow<GpsTestUiState> = _state.asStateFlow()

    /** Tests run today (Africa/Nairobi), newest first: the "all spots" list of mockup T22. */
    val todayTests: StateFlow<List<GpsAccuracyTestEntity>> = repository.tests
        .map { tests ->
            val today = LocalDate.now(NAIROBI)
            tests.filter { Instant.ofEpochMilli(it.runAtEpochMillis).atZone(NAIROBI).toLocalDate() == today }
                .sortedByDescending { it.runAtEpochMillis }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun updateForm(transform: (GpsTestForm) -> GpsTestForm) {
        form = transform(form)
        _state.update { current ->
            if (current is GpsTestUiState.Setup) current.copy(form = form) else current
        }
    }

    fun start() {
        val (errors, reference) = validate(form)
        if (!errors.isEmpty) {
            _state.value = GpsTestUiState.Setup(form, errors)
            return
        }
        if (!locationSource.hasPermission()) {
            _state.value = GpsTestUiState.Setup(form, message = R.string.error_permission)
            return
        }
        if (!locationSource.isLocationEnabled()) {
            _state.value = GpsTestUiState.Setup(form, message = R.string.error_location_off)
            return
        }
        job = viewModelScope.launch { run(form, reference) }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = GpsTestUiState.Setup(form)
    }

    /** Back to the form, keeping label and tester: repeat the test at the same spot. */
    fun runAgain() {
        _state.value = GpsTestUiState.Setup(form)
    }

    /** Back to the form for a new spot: keeps the tester, clears the spot and reference. */
    fun nextSpot() {
        form = GpsTestForm(testerName = form.testerName)
        _state.value = GpsTestUiState.Setup(form)
    }

    private suspend fun run(form: GpsTestForm, reference: GeoPoint?) {
        val durationMillis = config.durationSeconds * 1_000L
        val runAt = System.currentTimeMillis()
        val startedAt = SystemClock.elapsedRealtime()
        val fixes = mutableListOf<LocationFix>()
        var current: Double? = null

        fun publish() {
            _state.value = GpsTestUiState.Running(
                elapsedMillis = (SystemClock.elapsedRealtime() - startedAt).coerceAtMost(durationMillis),
                durationMillis = durationMillis,
                currentAccuracyM = current,
                hasReference = reference != null,
                summary = GpsAccuracy.summarize(fixes, reference, config),
                locationLabel = form.locationLabel.trim(),
                recentAccuracies = fixes.takeLast(CHART_POINTS).mapNotNull { it.accuracyM },
            )
        }

        publish()
        try {
            withTimeoutOrNull(durationMillis) {
                launch {
                    while (true) {
                        delay(TICK_MILLIS)
                        publish()
                    }
                }
                locationSource.fixes(config.sampleIntervalMillis).collect { fix ->
                    // Fused location can hand back a cached fix first; keep only fresh ones.
                    if (fix.timeEpochMillis >= runAt - STALE_TOLERANCE_MILLIS) {
                        fixes += fix
                        current = fix.accuracyM
                        publish()
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = GpsTestUiState.Setup(form, message = R.string.error_location_failed)
            return
        }

        val summary = GpsAccuracy.summarize(fixes, reference, config)
        val run = GpsTestRun(
            runAtEpochMillis = runAt,
            locationLabel = form.locationLabel.trim(),
            testerName = form.testerName.trim(),
            reference = reference,
            config = config,
            fixes = fixes.toList(),
            summary = summary,
        )
        val savedId = runCatching { repository.save(run) }.getOrNull()
        _state.value = GpsTestUiState.Finished(
            locationLabel = run.locationLabel,
            hasReference = reference != null,
            thresholdM = config.thresholdMeters,
            summary = summary,
            saved = savedId != null,
            savedId = savedId,
        )
    }

    private companion object {
        const val TICK_MILLIS = 250L
        const val STALE_TOLERANCE_MILLIS = 10_000L
        const val CHART_POINTS = 60
        val NAIROBI: ZoneId = ZoneId.of("Africa/Nairobi")
    }
}

/** Returns field errors and, when valid, the parsed reference point (or null if none given). */
internal fun validate(form: GpsTestForm): Pair<GpsTestFormErrors, GeoPoint?> {
    val latText = form.referenceLat.trim()
    val lngText = form.referenceLng.trim()
    val lat = latText.toDoubleOrNull()
    val lng = lngText.toDoubleOrNull()

    var latError: Int? = null
    var lngError: Int? = null
    if (latText.isNotEmpty() || lngText.isNotEmpty()) {
        if (latText.isEmpty() || lngText.isEmpty()) {
            if (latText.isEmpty()) latError = R.string.error_ref_both
            if (lngText.isEmpty()) lngError = R.string.error_ref_both
        }
        if (latText.isNotEmpty() && (lat == null || lat !in -90.0..90.0)) latError = R.string.error_lat
        if (lngText.isNotEmpty() && (lng == null || lng !in -180.0..180.0)) lngError = R.string.error_lng
    }

    val errors = GpsTestFormErrors(
        locationLabel = if (form.locationLabel.isBlank()) R.string.error_required else null,
        testerName = if (form.testerName.isBlank()) R.string.error_required else null,
        referenceLat = latError,
        referenceLng = lngError,
    )
    val reference = if (errors.isEmpty && lat != null && lng != null) GeoPoint(lat, lng) else null
    return errors to reference
}
