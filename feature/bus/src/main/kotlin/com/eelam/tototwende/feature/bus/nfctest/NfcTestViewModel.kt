package com.eelam.tototwende.feature.bus.nfctest

import android.app.Activity
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.model.NfcAttempt
import com.eelam.tototwende.core.model.NfcReadStats
import com.eelam.tototwende.core.model.NfcReadSummary
import com.eelam.tototwende.core.model.NfcTagRead
import com.eelam.tototwende.core.model.NfcTestConfig
import com.eelam.tototwende.core.nfc.NfcReader
import com.eelam.tototwende.core.nfc.NfcState
import com.eelam.tototwende.feature.bus.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NfcTestForm(
    val cardLabel: String = "",
    val testerName: String = "",
    val conditions: String = "",
)

data class NfcTestFormErrors(
    @StringRes val cardLabel: Int? = null,
    @StringRes val testerName: Int? = null,
) {
    val isEmpty get() = cardLabel == null && testerName == null
}

/** What the screen should signal for the latest attempt (sound, vibration, colour). */
enum class TapSignal { OK, FAILED, RANDOM_UID, MISSED }

sealed interface NfcTestUiState {
    data class Setup(
        val form: NfcTestForm = NfcTestForm(),
        val errors: NfcTestFormErrors = NfcTestFormErrors(),
    ) : NfcTestUiState

    data class Running(
        val cardLabel: String,
        val targetTaps: Int,
        val summary: NfcReadSummary,
        /** Newest first, at most [RECENT_LIMIT]. */
        val recent: List<NfcAttempt>,
        /** Increases with every attempt so the screen can play feedback once per attempt. */
        val signalSeq: Int,
        val signal: TapSignal?,
    ) : NfcTestUiState

    data class Finished(
        val cardLabel: String,
        val config: NfcTestConfig,
        val summary: NfcReadSummary,
        val saved: Boolean,
    ) : NfcTestUiState

    companion object {
        const val RECENT_LIMIT = 6
    }
}

@HiltViewModel
class NfcTestViewModel @Inject constructor(
    private val nfcReader: NfcReader,
    private val repository: NfcTestRepository,
) : ViewModel() {

    private val config = NfcTestConfig()
    val targetTaps: Int get() = config.targetTaps
    private var form = NfcTestForm()
    private val attempts = mutableListOf<NfcAttempt>()
    private var startedAt = 0L
    private var signalSeq = 0

    /** True while the finished session is being saved: late reads are ignored. */
    private var finishing = false

    val nfcState: StateFlow<NfcState> = nfcReader.state()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NfcState.ON)

    private val _state = MutableStateFlow<NfcTestUiState>(NfcTestUiState.Setup())
    val state: StateFlow<NfcTestUiState> = _state.asStateFlow()

    fun updateForm(transform: (NfcTestForm) -> NfcTestForm) {
        form = transform(form)
        _state.update { if (it is NfcTestUiState.Setup) it.copy(form = form) else it }
    }

    fun start() {
        val errors = NfcTestFormErrors(
            cardLabel = if (form.cardLabel.isBlank()) R.string.error_required else null,
            testerName = if (form.testerName.isBlank()) R.string.error_required else null,
        )
        if (!errors.isEmpty) {
            _state.value = NfcTestUiState.Setup(form, errors)
            return
        }
        attempts.clear()
        startedAt = System.currentTimeMillis()
        publish(signal = null)
    }

    /**
     * Collects card reads while running. Call from repeatOnLifecycle(RESUMED): reader mode
     * must only be on while the activity is in front. [activity] is not stored.
     */
    suspend fun collectReads(activity: Activity) {
        nfcReader.reads(activity)
            .catch { /* No NFC hardware: the screen already shows that. */ }
            .collect { read -> onRead(read) }
    }

    private fun onRead(read: NfcTagRead) {
        if (_state.value !is NfcTestUiState.Running || finishing) return
        attempts += NfcAttempt.Read(read)
        publish(
            signal = when {
                read.randomUid -> TapSignal.RANDOM_UID
                read.success -> TapSignal.OK
                else -> TapSignal.FAILED
            },
        )
    }

    /** The tester tapped a card and the tablet did not react. */
    fun markMissed() {
        if (_state.value !is NfcTestUiState.Running || finishing) return
        attempts += NfcAttempt.Missed(System.currentTimeMillis())
        publish(TapSignal.MISSED)
    }

    /** Removes the last "missed" mark, for when the button was pressed by mistake. */
    fun undoMissed() {
        val index = attempts.indexOfLast { it is NfcAttempt.Missed }
        if (index == -1 || _state.value !is NfcTestUiState.Running) return
        attempts.removeAt(index)
        publish(signal = null)
    }

    fun finish() {
        if (_state.value !is NfcTestUiState.Running || finishing) return
        finishing = true
        val summary = NfcReadStats.summarize(attempts, config)
        val run = NfcTestRun(
            startedAtEpochMillis = startedAt,
            endedAtEpochMillis = System.currentTimeMillis(),
            cardLabel = form.cardLabel.trim(),
            testerName = form.testerName.trim(),
            conditions = form.conditions.trim(),
            config = config,
            attempts = attempts.toList(),
            summary = summary,
        )
        viewModelScope.launch {
            val saved = runCatching { repository.save(run) }.isSuccess
            _state.value = NfcTestUiState.Finished(run.cardLabel, config, summary, saved)
            finishing = false
        }
    }

    /** Discards the session without saving. */
    fun cancel() {
        attempts.clear()
        _state.value = NfcTestUiState.Setup(form)
    }

    fun newSession() {
        _state.value = NfcTestUiState.Setup(form)
    }

    private fun publish(signal: TapSignal?) {
        if (signal != null) signalSeq++
        _state.value = NfcTestUiState.Running(
            cardLabel = form.cardLabel.trim(),
            targetTaps = config.targetTaps,
            summary = NfcReadStats.summarize(attempts, config),
            recent = attempts.asReversed().take(NfcTestUiState.RECENT_LIMIT),
            signalSeq = signalSeq,
            signal = signal,
        )
    }
}
