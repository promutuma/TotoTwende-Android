package com.eelam.tototwende.feature.parent.signin

import com.eelam.tototwende.core.network.demo.DemoServer
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.ErrorCodes
import com.eelam.tototwende.core.network.OtpVerifyRequest
import com.eelam.tototwende.feature.parent.data.PhoneNumbers
import com.eelam.tototwende.feature.parent.session.ParentSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SignInStep { PHONE, CODE }

enum class SignInError { PHONE_INVALID, CODE_WRONG, CODE_EXPIRED, TOO_MANY, UPDATE_REQUIRED, OFFLINE, SERVER }

data class SignInUiState(
    val step: SignInStep = SignInStep.PHONE,
    val phoneInput: String = "",
    val phone: String? = null,
    val code: String = "",
    val busy: Boolean = false,
    val error: SignInError? = null,
    /** Seconds until "Resend code" works again. */
    val resendIn: Int = 0,
    /** A new term: the number is fixed, only the code is asked for (N5). */
    val reverify: Boolean = false,
    val debug: Boolean = false,
    /** Demo: the number is filled in and the code is shown. */
    val demo: Boolean = false,
    val server: String = "",
    val done: Boolean = false,
    /** Bumped on every code sent: the SMS listener starts again for the new SMS. */
    val codesSent: Int = 0,
)

/**
 * Parent sign-in (notes 07 §3.1): phone number → SMS code → tokens. The mode becomes
 * `parent` only after the code is verified. Also used for the per-term re-verification,
 * with the stored number.
 */
@HiltViewModel
class SignInViewModel @Inject constructor(
    private val session: ParentSession,
    private val appInfo: AppInfo,
    savedState: SavedStateHandle,
) : ViewModel() {
    private val reverify = savedState.get<Boolean>(ARG_REVERIFY) == true

    private val _state = MutableStateFlow(
        SignInUiState(debug = appInfo.debug && !session.isDemo, server = session.baseUrl, reverify = reverify).let { s ->
            val stored = session.phone
            when {
                reverify && stored != null -> s.copy(phone = stored, phoneInput = stored)
                session.isDemo -> s.copy(demo = true, phoneInput = DemoServer.PHONE)
                else -> s
            }
        },
    )
    val state: StateFlow<SignInUiState> = _state.asStateFlow()

    init {
        if (reverify && session.phone != null) requestCode()
    }

    fun onPhone(v: String) = _state.update { it.copy(phoneInput = v.take(20), error = null) }

    fun onServer(v: String) = _state.update { it.copy(server = v) }

    fun onCode(v: String) {
        val digits = v.filter(Char::isDigit).take(6)
        _state.update { it.copy(code = digits, error = null) }
        if (digits.length == 6) verify()
    }

    fun digit(d: Char) = onCode(_state.value.code + d)

    fun deleteDigit() = _state.update { it.copy(code = it.code.dropLast(1), error = null) }

    fun changeNumber() = _state.update { it.copy(step = SignInStep.PHONE, code = "", error = null) }

    fun requestCode() {
        val s = _state.value
        if (s.busy) return
        val phone = s.phone?.takeIf { s.reverify } ?: PhoneNumbers.normalize(s.phoneInput)
        if (phone == null) {
            _state.update { it.copy(error = SignInError.PHONE_INVALID) }
            return
        }
        if (s.debug) session.setDebugServer(s.server)
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = session.publicApi().requestOtp(phone)
            _state.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(
                        busy = false,
                        step = SignInStep.CODE,
                        phone = phone,
                        code = "",
                        resendIn = RESEND_S,
                        codesSent = it.codesSent + 1,
                    )
                    is ApiResult.Offline -> it.copy(busy = false, error = SignInError.OFFLINE)
                    is ApiResult.Failed -> it.copy(
                        busy = false,
                        error = when (result.status) {
                            422 -> SignInError.PHONE_INVALID
                            429 -> SignInError.TOO_MANY
                            426 -> SignInError.UPDATE_REQUIRED
                            else -> SignInError.SERVER
                        },
                    )
                }
            }
            if (result is ApiResult.Ok) countdown()
        }
    }

    private suspend fun countdown() {
        while (_state.value.resendIn > 0) {
            delay(1_000)
            _state.update { it.copy(resendIn = (it.resendIn - 1).coerceAtLeast(0)) }
        }
    }

    private fun verify() {
        val s = _state.value
        val phone = s.phone ?: return
        if (s.busy || s.code.length != 6) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val body = OtpVerifyRequest(phone, s.code, appInfo.deviceModel.take(OtpVerifyRequest.MAX_DEVICE_NAME))
            when (val result = session.publicApi().verifyOtp(body)) {
                is ApiResult.Ok -> {
                    session.signIn(result.body, phone)
                    _state.update { it.copy(busy = false, done = true) }
                }
                is ApiResult.Offline -> _state.update { it.copy(busy = false, error = SignInError.OFFLINE) }
                is ApiResult.Failed -> _state.update {
                    it.copy(
                        busy = false,
                        code = "",
                        error = when {
                            result.code == ErrorCodes.OTP_EXPIRED -> SignInError.CODE_EXPIRED
                            result.status == 429 -> SignInError.TOO_MANY
                            result.status == 426 -> SignInError.UPDATE_REQUIRED
                            result.status == 422 -> SignInError.CODE_WRONG
                            else -> SignInError.SERVER
                        },
                    )
                }
            }
        }
    }

    companion object {
        const val ARG_REVERIFY = "reverify"
        const val RESEND_S = 60
    }
}
