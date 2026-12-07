package com.eelam.tototwende.feature.bus.cards

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.mode.DemoMode
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.BusApi
import com.eelam.tototwende.core.network.CardIssueClaimRequest
import com.eelam.tototwende.core.network.CardIssueSession
import com.eelam.tototwende.core.network.CardReadRequest
import com.eelam.tototwende.core.network.ErrorCodes
import com.eelam.tototwende.core.network.TabletHandler
import com.eelam.tototwende.core.nfc.NfcReader
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.session.SessionProblem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import javax.inject.Inject

enum class CardIssueStep { SESSIONS, CLAIM, READING }

/** Why a claim did not go through. */
enum class ClaimMessage { WRONG_PIN, LOCKED, NOT_COORDINATOR, CLOSED, OFFLINE, OTHER }

/** What happened to one card read. */
enum class CardSendResult {
    /** The office browser has it. */
    SENT,

    /** No network: tap the card again later. */
    OFFLINE,

    /** Not a 4, 7 or 10 byte UID (some phones and cards give a random one). */
    BAD_UID,

    /** The office closed the session, or its 10 minutes ran out. */
    CLOSED,

    /** A coordinator claimed the session on another tablet. */
    TAKEN_OVER,

    /** Any other refusal. */
    REFUSED,
}

/** One card read, with the UID masked to its last four characters. */
data class IssuedCard(val masked: String, val result: CardSendResult, val atMillis: Long)

data class CardIssueUiState(
    val enrolled: Boolean = true,
    val step: CardIssueStep = CardIssueStep.SESSIONS,
    val loading: Boolean = false,
    val sessions: List<CardIssueSession> = emptyList(),
    val problem: SessionProblem? = null,
    val session: CardIssueSession? = null,
    val handlers: List<TabletHandler> = emptyList(),
    val handlerId: String? = null,
    val pin: String = "",
    val claiming: Boolean = false,
    val claimMessage: ClaimMessage? = null,
    val reads: List<IssuedCard> = emptyList(),
    /** Debug build or demo: "Simulate a card" is shown (emulators and demo phones have no NFC). */
    val helpers: Boolean = false,
    /** Demo: the coordinator PIN is shown. */
    val demo: Boolean = false,
) {
    /** The session can take no more cards: go back to the list. */
    val sessionOver get() = reads.firstOrNull()?.result.let { it == CardSendResult.CLOSED || it == CardSendResult.TAKEN_OVER }
}

/**
 * Card issue mode (Q21, 7 Dec 2026): the school office opens a session on the dashboard
 * Cards page; here a transport coordinator picks it by its four-digit code, claims it
 * with their PIN, and taps each new card. Each UID goes to the office browser, which links
 * it to a pupil. The tablet keeps no UID: only a masked list of this visit's reads.
 */
@HiltViewModel
class CardIssueViewModel @Inject constructor(
    private val session: BusSession,
    private val nfc: NfcReader,
    appInfo: AppInfo,
    demo: DemoMode,
) : ViewModel() {
    private val _state = MutableStateFlow(
        CardIssueUiState(
            enrolled = session.api() != null,
            handlers = session.config.value?.handlers.orEmpty(),
            helpers = appInfo.debug || demo.isOn,
            demo = demo.isOn,
        ),
    )
    val state: StateFlow<CardIssueUiState> = _state.asStateFlow()

    /** One send at a time, so a card held on the reader is not sent twice at once. */
    private val sending = Mutex()
    private var lastUid: String? = null
    private var lastUidAt = 0L

    init {
        refresh()
    }

    fun refresh() {
        val api = session.api() ?: return _state.update { it.copy(enrolled = false) }
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, problem = null) }
        viewModelScope.launch {
            val result = api.cardIssueSessions()
            _state.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(loading = false, sessions = result.body.data)
                    is ApiResult.Offline -> it.copy(loading = false, problem = SessionProblem.OFFLINE)
                    is ApiResult.Failed -> it.copy(loading = false, problem = session.problemOf(result))
                }
            }
        }
    }

    fun pick(issueSession: CardIssueSession) = _state.update {
        it.copy(
            step = CardIssueStep.CLAIM,
            session = issueSession,
            handlers = session.config.value?.handlers.orEmpty(),
            handlerId = it.handlerId,
            pin = "",
            claimMessage = null,
        )
    }

    fun selectHandler(id: String) = _state.update { it.copy(handlerId = id, pin = "", claimMessage = null) }

    fun digit(d: Char) = _state.update { if (it.pin.length < PIN_LENGTH) it.copy(pin = it.pin + d, claimMessage = null) else it }

    fun deleteDigit() = _state.update { it.copy(pin = it.pin.dropLast(1)) }

    /** Back one step: from reading or claiming to the session list. */
    fun backToSessions() {
        _state.update { it.copy(step = CardIssueStep.SESSIONS, session = null, pin = "", claimMessage = null, reads = emptyList()) }
        refresh()
    }

    fun claim() {
        val s = _state.value
        val issueSession = s.session ?: return
        val handlerId = s.handlerId ?: return
        if (s.pin.length != PIN_LENGTH || s.claiming) return
        val api = session.api() ?: return
        _state.update { it.copy(claiming = true, claimMessage = null) }
        viewModelScope.launch {
            val result = api.claimCardIssueSession(issueSession.id, CardIssueClaimRequest(handlerId, s.pin))
            val message = when (result) {
                is ApiResult.Ok -> null
                is ApiResult.Offline -> ClaimMessage.OFFLINE
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(result) -> {
                        session.problemOf(result)
                        ClaimMessage.OTHER
                    }
                    result.code == ErrorCodes.PIN_INVALID -> ClaimMessage.WRONG_PIN
                    result.status == 423 || result.code == ErrorCodes.HANDLER_LOCKED -> ClaimMessage.LOCKED
                    result.status == 404 || result.code == ErrorCodes.ISSUE_SESSION_CLOSED -> ClaimMessage.CLOSED
                    // 422 on handler_id: not active, or not marked as a coordinator on the dashboard.
                    result.status == 422 -> ClaimMessage.NOT_COORDINATOR
                    else -> ClaimMessage.OTHER
                }
            }
            _state.update {
                it.copy(
                    claiming = false,
                    pin = "",
                    claimMessage = message,
                    step = if (message == null) CardIssueStep.READING else it.step,
                    reads = if (message == null) emptyList() else it.reads,
                )
            }
        }
    }

    /** Collect while the screen is resumed and the session is claimed. */
    suspend fun collectReads(activity: Activity) {
        nfc.reads(activity).catch { }.collect { read -> if (read.uidHex.isNotEmpty()) send(read.uidHex) }
    }

    /** Debug build and demo only: a made-up 7-byte UID. */
    fun simulateCard() {
        val bytes = ByteArray(7).also { SecureRandom().nextBytes(it) }
        bytes[0] = 0x04 // NXP, like the NTAG cards the pilot uses
        viewModelScope.launch { send(bytes.joinToString("") { "%02x".format(it) }) }
    }

    private suspend fun send(uidHex: String) = sending.withLock {
        val s = _state.value
        if (s.step != CardIssueStep.READING || s.sessionOver) return@withLock
        val issueSession = s.session ?: return@withLock
        val now = System.currentTimeMillis()
        // Reader mode reports a card again while it stays on the reader.
        if (uidHex == lastUid && now - lastUidAt < SAME_CARD_MS) return@withLock
        lastUid = uidHex
        lastUidAt = now

        val result = if (!CardReadRequest.UID_PATTERN.matches(uidHex)) {
            CardSendResult.BAD_UID
        } else {
            val api = session.api() ?: return@withLock
            when (val r = api.cardRead(CardReadRequest(issueSession.id, uidHex))) {
                is ApiResult.Ok -> CardSendResult.SENT
                is ApiResult.Offline -> CardSendResult.OFFLINE
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(r) -> {
                        session.problemOf(r)
                        CardSendResult.REFUSED
                    }
                    r.status == 404 || r.code == ErrorCodes.ISSUE_SESSION_CLOSED -> CardSendResult.CLOSED
                    r.status == 403 -> CardSendResult.TAKEN_OVER
                    else -> CardSendResult.REFUSED
                }
            }
        }
        if (result == CardSendResult.OFFLINE) lastUid = null // let the same card be tried again
        val card = IssuedCard(mask(uidHex), result, now)
        _state.update { it.copy(reads = (listOf(card) + it.reads).take(MAX_SHOWN)) }
    }

    private companion object {
        const val PIN_LENGTH = 6
        const val SAME_CARD_MS = 3_000L
        const val MAX_SHOWN = 20

        fun mask(uidHex: String) = "•••• " + uidHex.takeLast(4).uppercase()
    }
}
