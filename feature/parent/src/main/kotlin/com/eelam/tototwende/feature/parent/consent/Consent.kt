package com.eelam.tototwende.feature.parent.consent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.network.ApiClient
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.Child
import com.eelam.tototwende.core.network.ConsentRequest
import com.eelam.tototwende.core.network.ErrorCodes
import com.eelam.tototwende.core.network.PrivacyNotice
import com.eelam.tototwende.feature.parent.R
import com.eelam.tototwende.feature.parent.data.ChildrenRepository
import com.eelam.tototwende.feature.parent.session.ParentSession
import com.eelam.tototwende.feature.parent.ui.ErrorNote
import com.eelam.tototwende.feature.parent.ui.ParentScaffold
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.eelam.tototwende.core.designsystem.R as DsR

data class ConsentUiState(
    val loading: Boolean = true,
    val notice: PrivacyNotice? = null,
    val noticeAccepted: Boolean = false,
    /** Children still to ask, in order. */
    val queue: List<Child> = emptyList(),
    val index: Int = 0,
    val total: Int = 0,
    val saving: Boolean = false,
    val error: Boolean = false,
    val done: Boolean = false,
)

/**
 * Privacy notice, then consent for each child (mockups P4, P5): recorded per child,
 * never assumed from enrolment (N4). With a student id, asks for that child only.
 */
@HiltViewModel
class ConsentViewModel @Inject constructor(
    private val session: ParentSession,
    private val children: ChildrenRepository,
    savedState: SavedStateHandle,
) : ViewModel() {
    private val onlyStudent: String? = savedState.get<String>(ARG_STUDENT)?.takeIf { it.isNotBlank() }

    private val _state = MutableStateFlow(ConsentUiState())
    val state: StateFlow<ConsentUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = false) }
        viewModelScope.launch {
            val notice = session.call { privacyNotice(ApiClient.language(), onlyStudent) }
            val list = children.refresh()
            val pending = (list as? ApiResult.Ok)?.body.orEmpty().filter {
                if (onlyStudent != null) it.studentId == onlyStudent else it.consentStatus != Child.CONSENT_ACTIVE
            }
            _state.update {
                it.copy(
                    loading = false,
                    notice = (notice as? ApiResult.Ok)?.body,
                    error = notice !is ApiResult.Ok,
                    queue = pending,
                    total = pending.size,
                    index = 0,
                    done = notice is ApiResult.Ok && pending.isEmpty() && it.noticeAccepted,
                )
            }
        }
    }

    fun acceptNotice() = _state.update { it.copy(noticeAccepted = true, done = it.queue.isEmpty()) }

    /** Yes (consent with the version read) or Not now (skip; the child still rides). */
    fun answer(allow: Boolean) {
        val s = _state.value
        val child = s.queue.getOrNull(s.index) ?: return
        val notice = s.notice ?: return
        if (!allow) {
            next()
            return
        }
        _state.update { it.copy(saving = true, error = false) }
        viewModelScope.launch {
            val result = session.call { consent(child.studentId, ConsentRequest(accept = true, noticeVersion = notice.version)) }
            if (result is ApiResult.Failed && result.code == ErrorCodes.NOTICE_OUTDATED) {
                // A newer notice was published meanwhile: show it again.
                _state.update { it.copy(saving = false, noticeAccepted = false) }
                load()
                return@launch
            }
            _state.update { it.copy(saving = false, error = result !is ApiResult.Ok) }
            if (result is ApiResult.Ok) next()
        }
    }

    private fun next() = _state.update {
        val nextIndex = it.index + 1
        if (nextIndex >= it.queue.size) it.copy(done = true) else it.copy(index = nextIndex)
    }

    companion object {
        const val ARG_STUDENT = "studentId"
    }
}

@Composable
fun ConsentScreen(onDone: () -> Unit, onBack: (() -> Unit)?, viewModel: ConsentViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) {
        if (state.done) {
            onDone()
        }
    }
    val child = state.queue.getOrNull(state.index)
    ParentScaffold(
        title = stringResource(if (!state.noticeAccepted) R.string.privacy_title else R.string.consent_title),
        onBack = onBack,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                state.error && state.notice == null -> {
                    ErrorNote(stringResource(R.string.error_offline))
                    Button(onClick = viewModel::load) { Text(stringResource(R.string.retry)) }
                }
                !state.noticeAccepted -> PrivacySummary(state.notice, viewModel::acceptNotice)
                child != null -> ChildConsent(child, state, viewModel::answer)
            }
        }
    }
}

@Composable
private fun PrivacySummary(notice: PrivacyNotice?, onAccept: () -> Unit) {
    var full by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.privacy_intro), style = MaterialTheme.typography.bodyLarge)
    Point(DsR.drawable.ms_check_circle, R.string.privacy_use_title, R.string.privacy_use_body)
    Point(DsR.drawable.ms_do_not_disturb_on, R.string.privacy_never_title, R.string.privacy_never_body)
    Point(DsR.drawable.ms_family_restroom, R.string.privacy_who_title, R.string.privacy_who_body)
    Point(DsR.drawable.ms_schedule, R.string.privacy_how_long_title, R.string.privacy_how_long_body)
    Point(DsR.drawable.ms_settings, R.string.privacy_choice_title, R.string.privacy_choice_body)
    Button(onClick = onAccept, enabled = notice != null, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(stringResource(R.string.privacy_accept))
    }
    if (notice != null) {
        TextButton(onClick = { full = !full }) { Text(stringResource(if (full) R.string.privacy_hide_full else R.string.privacy_read_full)) }
        if (full) {
            Text(notice.title, style = MaterialTheme.typography.titleMedium)
            Text(notice.bodyMarkdown.replace(Regex("^#+ ", RegexOption.MULTILINE), ""), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.privacy_version, notice.version), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Point(icon: Int, title: Int, body: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(painterResource(icon), contentDescription = null, tint = BrandColors.TwendeGreen)
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ChildConsent(child: Child, state: ConsentUiState, onAnswer: (Boolean) -> Unit) {
    if (state.total > 1) Text(stringResource(R.string.consent_progress, state.index + 1, state.total), style = MaterialTheme.typography.labelLarge)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(child.firstName, style = MaterialTheme.typography.headlineSmall, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
            Text(child.school.name, style = MaterialTheme.typography.bodyMedium)
        }
    }
    Text(stringResource(R.string.consent_ask, child.firstName), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.consent_you_will_see), style = MaterialTheme.typography.labelLarge)
    Point(DsR.drawable.ms_directions_bus, R.string.consent_see_taps_title, R.string.consent_see_taps_body)
    Point(DsR.drawable.ms_location_on, R.string.consent_see_bus_title, R.string.consent_see_bus_body)
    Point(DsR.drawable.ms_do_not_disturb_on, R.string.consent_never_title, R.string.consent_never_body)
    Text(
        stringResource(R.string.consent_not_now_note, child.firstName),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.error) ErrorNote(stringResource(R.string.error_offline))
    Button(onClick = { onAnswer(true) }, enabled = !state.saving, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(stringResource(R.string.consent_yes, child.firstName))
    }
    OutlinedButton(onClick = { onAnswer(false) }, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.consent_not_now))
    }
}
