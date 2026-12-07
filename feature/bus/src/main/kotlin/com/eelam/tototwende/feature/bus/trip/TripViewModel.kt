package com.eelam.tototwende.feature.bus.trip

import com.eelam.tototwende.core.mode.DemoMode
import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.database.bus.BusTapEntity
import com.eelam.tototwende.core.database.bus.BusTripEntity
import com.eelam.tototwende.core.database.bus.RosterStopEntity
import com.eelam.tototwende.core.database.bus.RosterStudentEntity
import com.eelam.tototwende.core.database.bus.SyncStatus
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.nfc.NfcReader
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.sync.UploadSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One rider on the manifest. */
data class ManifestRow(val student: RosterStudentEntity, val stopName: String?, val state: RiderState)

enum class RiderState { EXPECTED, ON_BUS, DROPPED_OFF }

/** A delay, breakdown or emergency report and whether the school has it yet ([SyncStatus]). */
data class ReportView(val kind: String, val syncStatus: String)

data class TripUiState(
    val trip: BusTripEntity? = null,
    val manifest: List<ManifestRow> = emptyList(),
    val stops: List<RosterStopEntity> = emptyList(),
    val taps: List<BusTapEntity> = emptyList(),
    val moving: Boolean = false,
    val manualAllowed: Boolean = false,
    val debug: Boolean = false,
) {
    val expected get() = manifest.size
    val onBus get() = manifest.count { it.state == RiderState.ON_BUS }
    val droppedOff get() = manifest.count { it.state == RiderState.DROPPED_OFF }

    /** Next stop: the first, in route order, where someone is still to board or alight. */
    val nextStop: RosterStopEntity?
        get() {
            val waiting = manifest.filter {
                (trip?.direction == "am" && it.state == RiderState.EXPECTED) || (trip?.direction != "am" && it.state == RiderState.ON_BUS)
            }.mapNotNull { it.student.stopId }.toSet()
            return stops.firstOrNull { it.id in waiting }
        }
}

/** The running trip: tap screen, manifest and end-of-trip reconciliation (notes 07 §2.2). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TripViewModel @Inject constructor(
    private val trips: TripRepository,
    private val databases: BusDatabaseProvider,
    private val tracker: LocationTracker,
    private val nfc: NfcReader,
    private val session: BusSession,
    settings: UploadSettings,
    appInfo: AppInfo,
    demo: DemoMode,
) : ViewModel() {
    /** Shown with Emergency. The demo shows a sample number until one is set. */
    val officePhone: StateFlow<String?> = settings.officePhone
        .map { it ?: DEMO_OFFICE_PHONE.takeIf { demo.isOn } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, settings.officePhone.value ?: DEMO_OFFICE_PHONE.takeIf { demo.isOn })

    /** Debug build or demo: "Simulate tap" is shown. */
    private val helpers = appInfo.debug || demo.isOn
    private val trip = trips.observeActive().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val state: StateFlow<TripUiState> = trip.flatMapLatest { t ->
        if (t == null) return@flatMapLatest flowOf(TripUiState(debug = helpers))
        combine(
            trips.observeRiders(t.routeId),
            trips.observeStops(t.routeId),
            databases.db.taps().observeForTrip(t.id),
            tracker.state,
            session.config,
        ) { riders, stops, taps, tracking, config ->
            val prior = taps.map { PriorTap(it.studentId, TapKind.of(it.kind), LocalResult.of(it.localResult) ?: LocalResult.UNKNOWN_CARD, it.deviceTime) }
            val onBus = TapRules.onBus(prior)
            val dropped = TapRules.droppedOff(prior)
            val stopNames = stops.associate { it.id to it.name }
            TripUiState(
                trip = t,
                // N4: only trackable riders are on the manifest.
                manifest = riders.filter { it.trackable }.map { s ->
                    ManifestRow(
                        s,
                        s.stopId?.let(stopNames::get),
                        when (s.id) {
                            in onBus -> RiderState.ON_BUS
                            in dropped -> RiderState.DROPPED_OFF
                            else -> RiderState.EXPECTED
                        },
                    )
                },
                stops = stops,
                taps = taps,
                moving = tracking.moving,
                manualAllowed = config?.settings?.manualTapAllowed == true,
                debug = helpers,
            )
        }
    }.catch { emit(TripUiState()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripUiState(debug = helpers))

    private val _lastTap = MutableStateFlow<TapView?>(null)
    val lastTap: StateFlow<TapView?> = _lastTap.asStateFlow()

    /** Increments on every shown tap, so the same result twice still plays the sound. */
    private val _tapSeq = MutableStateFlow(0)
    val tapSeq: StateFlow<Int> = _tapSeq.asStateFlow()

    val tripEnded = trip.map { it == null }

    /** Reader mode while the tap screen is resumed (call inside repeatOnLifecycle(RESUMED)). */
    suspend fun collectReads(activity: Activity) {
        nfc.reads(activity).catch { }.collect { read -> show(trips.tap(read.uidHex, read.atEpochMillis)) }
    }

    /** Debug builds: a tap with the rider's first card, or an unknown card. */
    fun simulateTap(studentId: String?) {
        viewModelScope.launch {
            val t = trip.value ?: return@launch
            val hash = studentId?.let { databases.db.roster().cardsOf(t.routeId, it).firstOrNull() } ?: UNKNOWN_HASH
            show(trips.tapHash(t, hash))
        }
    }

    fun manualMark(studentId: String) {
        viewModelScope.launch { show(trips.manualMark(studentId)) }
    }

    private fun show(view: TapView?) {
        view ?: return
        _lastTap.value = view
        _tapSeq.value++
    }

    private val _report = MutableStateFlow<Pair<String, String>?>(null)

    /** The report just made, with its send status: shown until the handler closes it. */
    val report: StateFlow<ReportView?> = _report.flatMapLatest { r ->
        if (r == null) {
            flowOf(null)
        } else {
            databases.db.tripEvents().observe(r.second).map { ReportView(r.first, it?.syncStatus ?: SyncStatus.PENDING) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun reportEvent(kind: String) {
        viewModelScope.launch {
            val id = trips.reportEvent(kind) ?: return@launch
            _report.value = kind to id
        }
    }

    fun closeReport() {
        _report.value = null
    }

    fun endTrip(confirmedWalkthrough: Boolean, onDone: () -> Unit) {
        val unresolved = state.value.manifest.filter { it.state == RiderState.ON_BUS }.map { it.student.id }
        viewModelScope.launch {
            trips.end(confirmedWalkthrough, unresolved)
            onDone()
        }
    }

    private companion object {
        /** A hash no card has: shows the "unknown card" result. */
        const val UNKNOWN_HASH = "0000000000000000000000000000000000000000000000000000000000000000"

        /** The demo school's office line (the same as the parent demo's). */
        const val DEMO_OFFICE_PHONE = "+254 700 000 001"
    }
}
