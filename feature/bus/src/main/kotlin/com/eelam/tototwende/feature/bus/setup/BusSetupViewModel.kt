package com.eelam.tototwende.feature.bus.setup

import com.eelam.tototwende.core.network.demo.DemoServer
import com.eelam.tototwende.core.network.demo.DEMO_BASE_URL
import com.eelam.tototwende.core.mode.DemoMode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.EnrolOutcome
import com.eelam.tototwende.core.network.EnrolRequest
import com.eelam.tototwende.core.network.FieldTestApi
import com.eelam.tototwende.feature.bus.device.DeviceCheck
import com.eelam.tototwende.feature.bus.device.DeviceStatusMonitor
import com.eelam.tototwende.feature.bus.roster.RosterRepository
import com.eelam.tototwende.feature.bus.session.BusRuntime
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.settings.EnrolMessage
import com.eelam.tototwende.feature.bus.settings.UploadSettingsViewModel
import com.eelam.tototwende.feature.bus.sync.UploadSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

enum class SetupStep { CHECK, ENROL }

data class BusSetupUiState(
    val step: SetupStep = SetupStep.CHECK,
    val check: DeviceCheck = DeviceCheck(),
    val nfcOn: Boolean = false,
    val locationPermission: Boolean = false,
    val debug: Boolean = false,
    /** Demo (sample data inside the app): code, PIN and server are filled in. */
    val demo: Boolean = false,
    val serverUrl: String = "",
    val code: String = "",
    val label: String = "",
    val pin: String = "",
    val pinConfirm: String = "",
    val urlError: Boolean = false,
    val codeError: Boolean = false,
    val pinError: Boolean = false,
    val enrolling: Boolean = false,
    val message: EnrolMessage? = null,
    /** Enrolled and bus mode written: leave the setup. */
    val done: Boolean = false,
) {
    /** Approved-device check (notes 07 §2.1) plus what bus mode needs switched on. */
    val ready: Boolean get() = check.approved && nfcOn && locationPermission
}

/**
 * "School bus tablet" procedure (notes 07 §1.2): the approved-device check, then the
 * 8-character code from the school dashboard (`POST /device/enrol`). Bus mode is written
 * only when enrolment succeeds; leaving earlier returns to the chooser.
 */
@HiltViewModel
class BusSetupViewModel @Inject constructor(
    private val monitor: DeviceStatusMonitor,
    private val location: LocationSource,
    private val settings: UploadSettings,
    private val session: BusSession,
    private val roster: RosterRepository,
    private val runtime: BusRuntime,
    private val modes: ModeStore,
    private val appInfo: AppInfo,
    demo: DemoMode,
) : ViewModel() {
    private val _state = MutableStateFlow(
        if (demo.isOn) {
            BusSetupUiState(
                demo = true,
                serverUrl = DEMO_BASE_URL,
                code = DemoServer.ENROLMENT_CODE,
                label = "Demo tablet",
                pin = DemoServer.PIN,
                pinConfirm = DemoServer.PIN,
            )
        } else {
            BusSetupUiState(
                debug = appInfo.debug,
                // Never offer the demo's address after a demo was left.
                serverUrl = settings.lastBaseUrl.takeIf { it != DEMO_BASE_URL }.orEmpty().ifBlank { appInfo.apiBaseUrl },
            )
        },
    )
    val state: StateFlow<BusSetupUiState> = _state.asStateFlow()

    init {
        refreshCheck()
    }

    fun refreshCheck() = _state.update {
        it.copy(check = monitor.deviceCheck(), nfcOn = monitor.nfcOn(), locationPermission = location.hasPermission())
    }

    /** Debug builds and the demo may go on without NFC (the emulator has none) to try the flow. */
    fun toEnrol() = _state.update { if (it.ready || it.debug || it.demo) it.copy(step = SetupStep.ENROL) else it }

    fun backToCheck() = _state.update { it.copy(step = SetupStep.CHECK, message = null) }

    fun onUrlChange(v: String) = _state.update { it.copy(serverUrl = v, urlError = false, message = null) }

    fun onCodeChange(v: String) = _state.update { it.copy(code = v.take(19), codeError = false, message = null) }

    fun onLabelChange(v: String) = _state.update { it.copy(label = v.take(UploadSettingsViewModel.LABEL_MAX)) }

    fun onPinChange(v: String) = _state.update { it.copy(pin = v.filter(Char::isDigit).take(PIN_LENGTH), pinError = false) }

    fun onPinConfirmChange(v: String) = _state.update { it.copy(pinConfirm = v.filter(Char::isDigit).take(PIN_LENGTH), pinError = false) }

    fun enrol() {
        val s = _state.value
        if (s.enrolling) return
        val code = UploadSettingsViewModel.normalizeCode(s.code)
        val urlOk = UploadSettingsViewModel.isValidServerUrl(s.serverUrl)
        val codeOk = code.length == CODE_LENGTH
        val pinOk = s.pin.length == PIN_LENGTH && s.pin == s.pinConfirm
        if (!urlOk || !codeOk || !pinOk) {
            _state.update { it.copy(urlError = !urlOk, codeError = !codeOk, pinError = !pinOk) }
            return
        }
        _state.update { it.copy(enrolling = true, message = null) }
        viewModelScope.launch {
            val request = EnrolRequest(
                code = code,
                label = s.label.trim().ifBlank { null }?.take(UploadSettingsViewModel.LABEL_MAX),
                model = appInfo.deviceModel.take(100),
                appVersion = appInfo.versionName.take(30),
            )
            val message = when (val outcome = FieldTestApi.enrol(s.serverUrl, request, appInfo.versionName)) {
                is EnrolOutcome.Enrolled -> {
                    settings.saveEnrolment(s.serverUrl, outcome.response)
                    session.setCoordinatorPin(s.pin)
                    modes.set(AppMode.BUS)
                    withTimeoutOrNull(10_000) {
                        session.refreshConfig()
                        roster.refreshAll()
                    }
                    runtime.start()
                    EnrolMessage.Enrolled
                }
                is EnrolOutcome.InvalidCode -> EnrolMessage.InvalidCode(outcome.otherField)
                EnrolOutcome.TooManyTries -> EnrolMessage.TooManyTries
                EnrolOutcome.UpdateRequired -> EnrolMessage.UpdateRequired
                is EnrolOutcome.Failed -> EnrolMessage.Failed(outcome.reason)
            }
            _state.update { it.copy(enrolling = false, message = message, done = message == EnrolMessage.Enrolled) }
        }
    }

    companion object {
        const val CODE_LENGTH = 8
        const val PIN_LENGTH = 6
    }
}
