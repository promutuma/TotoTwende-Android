package com.eelam.tototwende.feature.bus.trip

import com.eelam.tototwende.core.mode.DemoMode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.database.bus.RosterRouteEntity
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.DeviceConfig
import com.eelam.tototwende.core.nfc.NfcReader
import com.eelam.tototwende.core.nfc.NfcState
import com.eelam.tototwende.feature.bus.device.BatteryState
import com.eelam.tototwende.feature.bus.device.DeviceStatusMonitor
import com.eelam.tototwende.feature.bus.device.NetworkKind
import com.eelam.tototwende.feature.bus.roster.RosterRepository
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.session.SessionProblem
import com.eelam.tototwende.feature.bus.sync.BusSyncScheduler
import com.eelam.tototwende.feature.bus.sync.BusSyncer
import com.eelam.tototwende.feature.bus.sync.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

/** Live tablet status for the pre-trip chips (notes 07 §2.2 Home). */
data class TabletStatus(
    val accuracyM: Double? = null,
    val gpsPermission: Boolean = false,
    val gpsOn: Boolean = false,
    val nfc: NfcState = NfcState.NOT_PRESENT,
    val network: NetworkKind = NetworkKind.NONE,
    val battery: BatteryState? = null,
    val pending: Int = 0,
)

data class BusHomeUiState(
    /** Demo: the handler PIN is shown. */
    val demo: Boolean = false,
    val config: DeviceConfig? = null,
    val routes: List<RosterRouteEntity> = emptyList(),
    val selectedRouteId: String? = null,
    val selectedHandlerId: String? = null,
    val pin: String = "",
    val starting: Boolean = false,
    val message: HomeMessage? = null,
    val refreshing: Boolean = false,
    val refreshProblem: SessionProblem? = null,
    val coordinatorPinWrong: Boolean = false,
    val debug: Boolean = false,
)

sealed interface HomeMessage {
    data object WrongPin : HomeMessage

    data object HandlerLocked : HomeMessage

    data object OtherTripActive : HomeMessage

    data class Refused(val detail: String?) : HomeMessage

    data object NeedGpsAndNfc : HomeMessage
}

@HiltViewModel
class BusHomeViewModel @Inject constructor(
    private val session: BusSession,
    private val roster: RosterRepository,
    private val trips: TripRepository,
    private val databases: BusDatabaseProvider,
    private val monitor: DeviceStatusMonitor,
    private val location: LocationSource,
    private val nfc: NfcReader,
    private val syncer: BusSyncer,
    private val scheduler: BusSyncScheduler,
    appInfo: AppInfo,
    demo: DemoMode,
) : ViewModel() {
    /** Debug build or demo: NFC may be missing (emulator, demo phone). */
    private val helpers = appInfo.debug || demo.isOn
    private val _state = MutableStateFlow(BusHomeUiState(demo = demo.isOn, config = session.config.value, debug = helpers))
    val state: StateFlow<BusHomeUiState> = _state.asStateFlow()

    private val accuracy = MutableStateFlow<Double?>(null)

    /** Bumped on resume so permission and location switches are read again. */
    private val refreshTick = MutableStateFlow(0)

    private var gpsJob: kotlinx.coroutines.Job? = null

    val activeTrip = trips.observeActive().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val syncState: StateFlow<SyncState> = syncer.state

    val status: StateFlow<TabletStatus> = combine(
        // Re-read on resume (permission) and as soon as location is switched on or off.
        combine(accuracy, refreshTick, location.settingChanges().onStart { emit(Unit) }) { acc, _, _ -> acc },
        nfc.state(),
        monitor.network(),
        monitor.battery(),
        combine(
            databases.db.taps().observePending(),
            databases.db.pings().observePending(),
            databases.db.trips().observePendingStarts(),
        ) { a, b, c -> a + b + c },
    ) { acc, nfcState, network, battery, pending ->
        TabletStatus(acc, location.hasPermission(), location.isLocationEnabled(), nfcState, network, battery, pending)
    }.catch { emit(TabletStatus()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabletStatus())

    init {
        viewModelScope.launch {
            session.config.collect { config ->
                _state.update { s ->
                    s.copy(
                        config = config,
                        selectedHandlerId = s.selectedHandlerId?.takeIf { id -> config?.handlers?.any { it.id == id } == true },
                    )
                }
                preselectRoute()
            }
        }
        viewModelScope.launch {
            databases.db.roster().observeRoutes().collect { routes -> _state.update { it.copy(routes = routes) } }
        }
        startGps()
    }

    /**
     * Live accuracy for the GPS chip (coloured against 5 m). Called again on every resume,
     * so permission granted in Settings, or location switched on, is picked up.
     */
    fun startGps() {
        refreshTick.value++
        if (!location.hasPermission() || gpsJob?.isActive == true) return
        gpsJob = viewModelScope.launch {
            location.fixes(2_000).catch { }.collect { accuracy.value = it.accuracyM }
        }
    }

    /** Pre-selects the route whose direction matches the time of day. */
    private fun preselectRoute() = _state.update { s ->
        val routes = s.config?.routes.orEmpty()
        if (s.selectedRouteId != null && routes.any { it.id == s.selectedRouteId }) return@update s
        val direction = TapRules.directionFor(LocalTime.now())
        s.copy(selectedRouteId = (routes.firstOrNull { it.direction == direction } ?: routes.firstOrNull())?.id)
    }

    fun selectRoute(id: String) = _state.update { it.copy(selectedRouteId = id, message = null) }

    fun selectHandler(id: String) = _state.update { it.copy(selectedHandlerId = id, pin = "", message = null) }

    fun digit(d: Char) = _state.update { if (it.pin.length < PIN_LENGTH) it.copy(pin = it.pin + d, message = null) else it }

    fun deleteDigit() = _state.update { it.copy(pin = it.pin.dropLast(1)) }

    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true, refreshProblem = null) }
        viewModelScope.launch {
            val problem = session.refreshConfig() ?: roster.refreshAll()
            scheduler.requestSync()
            _state.update { it.copy(refreshing = false, refreshProblem = problem) }
        }
    }

    fun syncNow() {
        viewModelScope.launch { syncer.run() }
    }

    /** Start is allowed with GPS and NFC on (debug builds skip NFC: the emulator has none). */
    fun canStart(status: TabletStatus): Boolean {
        val s = _state.value
        val hardware = status.gpsPermission && status.gpsOn && (status.nfc == NfcState.ON || helpers)
        return hardware && s.selectedRouteId != null && s.selectedHandlerId != null && s.pin.length == PIN_LENGTH && !s.starting
    }

    fun start() {
        val s = _state.value
        val config = s.config ?: return
        val route = config.routes.firstOrNull { it.id == s.selectedRouteId } ?: return
        val handler = config.handlers.firstOrNull { it.id == s.selectedHandlerId } ?: return
        if (!canStart(status.value)) {
            _state.update { it.copy(message = HomeMessage.NeedGpsAndNfc) }
            return
        }
        _state.update { it.copy(starting = true, message = null) }
        viewModelScope.launch {
            val outcome = trips.start(route, route.direction, handler, s.pin)
            _state.update {
                it.copy(
                    starting = false,
                    pin = "",
                    message = when (outcome) {
                        StartOutcome.WrongPin -> HomeMessage.WrongPin
                        StartOutcome.HandlerLocked -> HomeMessage.HandlerLocked
                        StartOutcome.OtherTripActive -> HomeMessage.OtherTripActive
                        is StartOutcome.Refused -> HomeMessage.Refused(outcome.detail)
                        else -> null
                    },
                )
            }
        }
    }

    fun checkCoordinatorPin(pin: String): Boolean {
        val ok = session.checkCoordinatorPin(pin)
        _state.update { it.copy(coordinatorPinWrong = !ok) }
        return ok
    }

    fun clearCoordinatorError() = _state.update { it.copy(coordinatorPinWrong = false) }

    private companion object {
        const val PIN_LENGTH = 6
    }
}
