package com.eelam.tototwende.feature.bus.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.core.nfc.NfcReader
import com.eelam.tototwende.core.nfc.NfcState
import com.eelam.tototwende.feature.bus.device.BatteryState
import com.eelam.tototwende.feature.bus.device.DeviceCheck
import com.eelam.tototwende.feature.bus.device.DeviceStatusMonitor
import com.eelam.tototwende.feature.bus.device.NetworkKind
import com.eelam.tototwende.feature.bus.route.RecorderState
import com.eelam.tototwende.feature.bus.route.RouteRecorder
import com.eelam.tototwende.feature.bus.sync.UploadSettings
import com.eelam.tototwende.core.mode.DemoMode
import com.eelam.tototwende.core.model.AppInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

sealed interface GpsStatus {
    data object NoPermission : GpsStatus
    data object LocationOff : GpsStatus
    data object Searching : GpsStatus
    data object Error : GpsStatus
    data class Fix(val accuracyM: Double?) : GpsStatus
}

data class HomeUiState(
    val gps: GpsStatus = GpsStatus.Searching,
    val nfc: NfcState = NfcState.NOT_PRESENT,
    val network: NetworkKind? = null,
    val battery: BatteryState? = null,
    val deviceCheck: DeviceCheck = DeviceCheck(),
    val pendingUploads: Int = 0,
    /** Route name while a route recording runs in the background. */
    val recordingRoute: String? = null,
    /** Enrolled in a school: card issue needs the school's server. */
    val enrolled: Boolean = false,
    /** Debug build or demo: tools that need NFC stay open without it. */
    val helpers: Boolean = false,
)

private data class Environment(val permission: Boolean, val locationOn: Boolean, val check: DeviceCheck)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val locationSource: LocationSource,
    private val monitor: DeviceStatusMonitor,
    nfcReader: NfcReader,
    gpsTestDao: GpsTestDao,
    nfcTestDao: NfcTestDao,
    routeRecordingDao: RouteRecordingDao,
    routeRecorder: RouteRecorder,
    private val uploadSettings: UploadSettings,
    appInfo: AppInfo,
    demo: DemoMode,
) : ViewModel() {
    private val helpers = appInfo.debug || demo.isOn

    /** Bumped on resume and after permission prompts: settings may have changed meanwhile. */
    private val refresh = MutableStateFlow(0)

    private val environment: Flow<Environment> = refresh.map {
        Environment(
            permission = locationSource.hasPermission(),
            locationOn = locationSource.isLocationEnabled(),
            check = monitor.deviceCheck(),
        )
    }

    private val gps: Flow<GpsStatus> = environment.flatMapLatest { env ->
        when {
            !env.permission -> flowOf(GpsStatus.NoPermission)
            !env.locationOn -> flowOf(GpsStatus.LocationOff)
            else -> locationSource.fixes(intervalMillis = 1_000)
                .map<_, GpsStatus> { GpsStatus.Fix(it.accuracyM) }
                .onStart { emit(GpsStatus.Searching) }
                .catch { emit(GpsStatus.Error) }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        combine(gps, environment, routeRecorder.state) { g, env, rec ->
            Triple(g, env.check, (rec as? RecorderState.Recording)?.routeName)
        },
        nfcReader.state(),
        monitor.network(),
        monitor.battery(),
        combine(
            gpsTestDao.observePendingCount(),
            nfcTestDao.observePendingCount(),
            routeRecordingDao.observePendingCount(),
        ) { g, n, r -> g + n + r },
    ) { (gps, check, recordingRoute), nfc, network, battery, pending ->
        HomeUiState(gps, nfc, network, battery, check, pending, recordingRoute, uploadSettings.target.value != null, helpers)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refresh() = refresh.update { it + 1 }

    /** The school office number shown with Emergency (field tools, coordinator only). */
    val officePhone: StateFlow<String?> = uploadSettings.officePhone

    /** False when [phone] is not a phone number; null or blank removes it. */
    fun saveOfficePhone(phone: String?): Boolean {
        if (!phone.isNullOrBlank() && !UploadSettings.isValidPhone(phone)) return false
        uploadSettings.setOfficePhone(phone)
        return true
    }
}
