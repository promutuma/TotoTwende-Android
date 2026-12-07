package com.eelam.tototwende.feature.bus.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.EnrolOutcome
import com.eelam.tototwende.core.network.EnrolRequest
import com.eelam.tototwende.core.network.FieldTestApi
import com.eelam.tototwende.feature.bus.sync.Enrolment
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import com.eelam.tototwende.feature.bus.sync.UploadSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject

/** How the last enrol attempt ended. */
sealed interface EnrolMessage {
    data object Enrolled : EnrolMessage

    /** [otherField]: the server refused another field than the code (see EnrolOutcome). */
    data class InvalidCode(val otherField: String?) : EnrolMessage

    data object TooManyTries : EnrolMessage

    data object UpdateRequired : EnrolMessage

    data class Failed(val reason: String) : EnrolMessage
}

data class UploadSettingsUiState(
    val serverUrl: String = "",
    val code: String = "",
    val label: String = "",
    val urlError: Boolean = false,
    val codeError: Boolean = false,
    val enrolling: Boolean = false,
    val message: EnrolMessage? = null,
    /** null when this tablet is not enrolled. */
    val enrolment: Enrolment? = null,
)

@HiltViewModel
class UploadSettingsViewModel @Inject constructor(
    private val settings: UploadSettings,
    private val scheduler: UploadScheduler,
    private val appInfo: AppInfo,
) : ViewModel() {
    private val _state = MutableStateFlow(
        UploadSettingsUiState(serverUrl = settings.lastBaseUrl, enrolment = settings.enrolment.value),
    )
    val state: StateFlow<UploadSettingsUiState> = _state.asStateFlow()

    fun onUrlChange(value: String) = _state.update { it.copy(serverUrl = value, urlError = false, message = null) }

    fun onCodeChange(value: String) = _state.update { it.copy(code = value, codeError = false, message = null) }

    fun onLabelChange(value: String) = _state.update { it.copy(label = value.take(LABEL_MAX), message = null) }

    fun enrol() {
        val s = _state.value
        if (s.enrolling) return
        val urlOk = isValidServerUrl(s.serverUrl)
        val code = normalizeCode(s.code)
        val codeOk = code.length in 1..CODE_MAX
        if (!urlOk || !codeOk) {
            _state.update { it.copy(urlError = !urlOk, codeError = !codeOk) }
            return
        }
        _state.update { it.copy(enrolling = true, message = null) }
        viewModelScope.launch {
            val request = EnrolRequest(
                code = code,
                label = s.label.trim().ifBlank { "Field test ${appInfo.deviceModel}" }.take(LABEL_MAX),
                model = appInfo.deviceModel.take(100),
                appVersion = appInfo.versionName.take(30),
            )
            val message = when (val outcome = FieldTestApi.enrol(s.serverUrl, request, appInfo.versionName)) {
                is EnrolOutcome.Enrolled -> {
                    settings.saveEnrolment(s.serverUrl, outcome.response)
                    scheduler.requestUpload()
                    EnrolMessage.Enrolled
                }
                is EnrolOutcome.InvalidCode -> EnrolMessage.InvalidCode(outcome.otherField)
                EnrolOutcome.TooManyTries -> EnrolMessage.TooManyTries
                EnrolOutcome.UpdateRequired -> EnrolMessage.UpdateRequired
                is EnrolOutcome.Failed -> EnrolMessage.Failed(outcome.reason)
            }
            _state.update {
                it.copy(
                    enrolling = false,
                    message = message,
                    code = if (message == EnrolMessage.Enrolled) "" else it.code,
                    enrolment = settings.enrolment.value,
                )
            }
        }
    }

    companion object {
        const val LABEL_MAX = 60
        const val CODE_MAX = 16

        fun isValidServerUrl(input: String): Boolean {
            if (input.isBlank()) return false
            val url = FieldTestApi.normalizeBaseUrl(input).toHttpUrlOrNull() ?: return false
            return url.host.isNotBlank() && (url.scheme == "https" || url.scheme == "http")
        }

        /** Codes are read off a screen: ignore case, spaces and dashes. */
        fun normalizeCode(input: String): String = input.filter { it.isLetterOrDigit() }.uppercase()
    }
}
