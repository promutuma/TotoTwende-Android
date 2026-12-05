package com.eelam.tototwende.feature.bus.settings

import androidx.lifecycle.ViewModel
import com.eelam.tototwende.core.network.FieldTestApi
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import com.eelam.tototwende.feature.bus.sync.UploadSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject

data class UploadSettingsUiState(
    val serverUrl: String = "",
    val token: String = "",
    val urlError: Boolean = false,
    val tokenError: Boolean = false,
    val saved: Boolean = false,
)

@HiltViewModel
class UploadSettingsViewModel @Inject constructor(
    private val settings: UploadSettings,
    private val scheduler: UploadScheduler,
) : ViewModel() {
    private val _state = MutableStateFlow(
        settings.target.value.let { UploadSettingsUiState(serverUrl = it?.baseUrl.orEmpty(), token = it?.token.orEmpty()) },
    )
    val state: StateFlow<UploadSettingsUiState> = _state.asStateFlow()

    fun onUrlChange(value: String) = _state.update { it.copy(serverUrl = value, urlError = false, saved = false) }

    fun onTokenChange(value: String) = _state.update { it.copy(token = value, tokenError = false, saved = false) }

    fun save() {
        val s = _state.value
        val urlOk = isValidServerUrl(s.serverUrl)
        val tokenOk = s.token.isNotBlank()
        if (!urlOk || !tokenOk) {
            _state.update { it.copy(urlError = !urlOk, tokenError = !tokenOk) }
            return
        }
        settings.save(s.serverUrl, s.token)
        scheduler.requestUpload()
        _state.update { it.copy(saved = true) }
    }

    companion object {
        fun isValidServerUrl(input: String): Boolean {
            if (input.isBlank()) return false
            val url = FieldTestApi.normalizeBaseUrl(input).toHttpUrlOrNull() ?: return false
            return url.host.isNotBlank() && (url.scheme == "https" || url.scheme == "http")
        }
    }
}
