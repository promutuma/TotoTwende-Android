package com.eelam.tototwende.feature.parent.session

import com.eelam.tototwende.core.network.demo.DEMO_BASE_URL
import com.eelam.tototwende.core.mode.DemoMode
import android.content.Context
import com.eelam.tototwende.core.auth.SecureStores
import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.ApiClient
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.ErrorCodes
import com.eelam.tototwende.core.network.Guardian
import com.eelam.tototwende.core.network.ParentApi
import com.eelam.tototwende.core.network.ParentTokens
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Where the parent's sign-in stands. */
enum class AuthState {
    /** A refresh token is stored; calls work (refreshing the access token as needed). */
    SIGNED_IN,

    /** No usable refresh token (expired, revoked, or never signed in): SMS code again. */
    NEEDS_SIGN_IN,

    /** A new school term started: confirm the number with an SMS code (N5). */
    REVERIFY,
}

/**
 * The parent's session (notes 07 §3.2): the access token lives in memory only; the
 * refresh token (30 days, rotated on every refresh) is kept encrypted in the parent
 * [SecureStores] entry. Every call goes through [call], which refreshes once on 401 and
 * moves to [AuthState.REVERIFY] on `term_reverification_required`.
 */
@Singleton
class ParentSession @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val stores: SecureStores,
    private val modes: ModeStore,
    private val appInfo: AppInfo,
    private val demo: DemoMode,
) {
    private val prefs = context.getSharedPreferences("parent", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    @Volatile private var accessToken: String? = null

    @Volatile private var accessExpiresAt: Long = 0

    private val _auth = MutableStateFlow(if (stores.parent.contains(KEY_REFRESH)) AuthState.SIGNED_IN else AuthState.NEEDS_SIGN_IN)
    val auth: StateFlow<AuthState> = _auth.asStateFlow()

    private val _guardian = MutableStateFlow(readGuardian())
    val guardian: StateFlow<Guardian?> = _guardian.asStateFlow()

    /** The server this build talks to; debug builds can point it at a developer machine. */
    val baseUrl: String
        get() = if (demo.isOn) DEMO_BASE_URL else prefs.getString(KEY_SERVER, null)?.takeIf { appInfo.debug } ?: appInfo.apiBaseUrl

    /** Demo: sample data answered inside the app. */
    val isDemo: Boolean get() = demo.isOn

    fun setDebugServer(url: String) {
        if (appInfo.debug) prefs.edit().putString(KEY_SERVER, url.trim()).apply()
    }

    /** The signed-in number in E.164 (kept for term re-verification); never shown in full. */
    val phone: String? get() = stores.parent.getString(KEY_PHONE)

    /** Client without a token: OTP request and verify. */
    fun publicApi(): ParentApi = ParentApi(baseUrl, appInfo.versionName, accessToken = { null })

    private fun authedApi(): ParentApi = ParentApi(baseUrl, appInfo.versionName, accessToken = { accessToken })

    /** Stores the tokens from OTP verify and enters parent mode. */
    suspend fun signIn(tokens: ParentTokens, phone: String) {
        store(tokens)
        stores.parent.putString(KEY_PHONE, phone)
        _auth.value = AuthState.SIGNED_IN
        modes.set(AppMode.PARENT)
    }

    /**
     * Runs one authorised call. Refreshes the access token first if it is missing or
     * about to expire, and once more on a 401.
     */
    suspend fun <T> call(block: suspend ParentApi.() -> ApiResult<T>): ApiResult<T> {
        if (accessToken == null || System.currentTimeMillis() > accessExpiresAt - 60_000) {
            refresh()?.let { return it }
        }
        val first = authedApi().block()
        if (first is ApiResult.Failed && first.status == 401) {
            refresh(force = true)?.let { return it }
            return authedApi().block()
        }
        return first
    }

    /** Null when a fresh access token is in place; otherwise the failure to report. */
    private suspend fun refresh(force: Boolean = false): ApiResult<Nothing>? = mutex.withLock {
        if (!force && accessToken != null && System.currentTimeMillis() < accessExpiresAt - 60_000) return null
        val refreshToken = stores.parent.getString(KEY_REFRESH) ?: run {
            _auth.value = AuthState.NEEDS_SIGN_IN
            return ApiResult.Failed(401, null)
        }
        when (val result = publicApi().refresh(refreshToken)) {
            is ApiResult.Ok -> {
                store(result.body)
                null
            }
            is ApiResult.Offline -> result
            is ApiResult.Failed -> {
                when {
                    result.status == 403 && result.code == ErrorCodes.TERM_REVERIFICATION_REQUIRED -> _auth.value = AuthState.REVERIFY
                    result.status == 401 -> {
                        // Expired, revoked, or reused: the family is gone.
                        clearTokens()
                        _auth.value = AuthState.NEEDS_SIGN_IN
                    }
                }
                result
            }
        }
    }

    private fun store(tokens: ParentTokens) {
        accessToken = tokens.accessToken
        accessExpiresAt = runCatching { Instant.parse(tokens.accessTokenExpiresAt).toEpochMilli() }.getOrDefault(System.currentTimeMillis() + 50 * 60_000)
        stores.parent.putString(KEY_REFRESH, tokens.refreshToken)
        updateGuardian(tokens.guardian)
    }

    fun updateGuardian(guardian: Guardian) {
        stores.parent.putString(KEY_GUARDIAN, ApiClient.json.encodeToString(Guardian.serializer(), guardian))
        _guardian.value = guardian
    }

    private fun readGuardian(): Guardian? = stores.parent.getString(KEY_GUARDIAN)?.let {
        runCatching { ApiClient.json.decodeFromString(Guardian.serializer(), it) }.getOrNull()
    }

    private fun clearTokens() {
        accessToken = null
        accessExpiresAt = 0
        stores.parent.remove(KEY_REFRESH)
    }

    /**
     * Signs out and erases parent data (notes 07 §1.3): server tokens revoked (this phone,
     * or every phone), refresh token, cached profile and children removed, back to the
     * chooser. Works offline too: the tokens then just expire on the server.
     */
    suspend fun signOut(everywhere: Boolean = false) {
        if (stores.parent.contains(KEY_REFRESH)) {
            runCatching { call { if (everywhere) logoutAll() else logout() } }
        }
        erase()
    }

    /** Removes every parent-mode trace from the device and clears the mode. */
    suspend fun erase() {
        clearTokens()
        stores.parent.destroy()
        val server = prefs.getString(KEY_SERVER, null)
        prefs.edit().clear().apply { if (server != null) putString(KEY_SERVER, server) }.apply()
        context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        _guardian.value = null
        _auth.value = AuthState.NEEDS_SIGN_IN
        modes.set(AppMode.UNSET)
    }

    companion object {
        private const val KEY_REFRESH = "refresh_token"
        private const val KEY_PHONE = "phone"
        private const val KEY_GUARDIAN = "guardian"
        private const val KEY_SERVER = "debug_server"

        /** Last children list, so Home shows the last known status at once, offline too. */
        const val CACHE_PREFS = "parent_cache"
    }
}
