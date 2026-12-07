package com.eelam.tototwende.core.network

import com.eelam.tototwende.core.network.demo.DEMO_BASE_URL
import com.eelam.tototwende.core.network.demo.DemoServer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit

/** The API family an install talks to; sent as `X-App-Mode` on every call. */
enum class ApiMode(val header: String) { BUS("bus"), PARENT("parent") }

/** How one call ended. */
sealed interface ApiResult<out T> {
    /** 2xx with a decoded body. */
    data class Ok<T>(val status: Int, val body: T) : ApiResult<T>

    /** The server answered with an error status. */
    data class Failed(val status: Int, val error: ApiError?, val rawBody: String? = null) : ApiResult<Nothing> {
        val code: String? get() = error?.code
    }

    /** No answer: offline, timeout, unreadable body. Safe to retry. */
    data class Offline(val reason: String) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(status, transform(body))
    is ApiResult.Failed -> this
    is ApiResult.Offline -> this
}

/** Error codes the app branches on (schema ErrorCode). Unknown codes are treated as generic. */
object ErrorCodes {
    const val APP_UPDATE_REQUIRED = "app_update_required"
    const val DEVICE_REVOKED = "device_revoked"
    const val TENANT_SUSPENDED = "tenant_suspended"
    const val PIN_INVALID = "pin_invalid"
    const val HANDLER_LOCKED = "handler_locked"
    const val TRIP_ALREADY_ACTIVE = "trip_already_active"
    const val TRIP_NOT_ACTIVE = "trip_not_active"
    const val ISSUE_SESSION_CLOSED = "issue_session_closed"
    const val OTP_INVALID = "otp_invalid"
    const val OTP_EXPIRED = "otp_expired"
    const val TERM_REVERIFICATION_REQUIRED = "term_reverification_required"
    const val NOTICE_OUTDATED = "notice_outdated"
    val USED = setOf(
        APP_UPDATE_REQUIRED, DEVICE_REVOKED, TENANT_SUSPENDED, PIN_INVALID, HANDLER_LOCKED,
        TRIP_ALREADY_ACTIVE, TRIP_NOT_ACTIVE, ISSUE_SESSION_CLOSED, OTP_INVALID, OTP_EXPIRED, TERM_REVERIFICATION_REQUIRED, NOTICE_OUTDATED,
    )
}

/** Retrofit and OkHttp set-up shared by every API client. */
object ApiClient {
    /** Leaves nulls out: the contract's optional fields are absent, not null. */
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Accepts "192.168.1.20:8080" or "https://host/" and returns "scheme://host/". */
    fun normalizeBaseUrl(input: String): String {
        val trimmed = input.trim()
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    /** `en` or `sw`, from the app's current locale. */
    fun language(): String = if (Locale.getDefault().language == "sw") "sw" else "en"

    internal inline fun <reified S> create(
        baseUrl: String,
        mode: ApiMode,
        appVersion: String,
        client: OkHttpClient,
        noinline token: () -> String?,
    ): S = Retrofit.Builder()
        .baseUrl(normalizeBaseUrl(baseUrl))
        .client(
            client.newBuilder()
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("Accept", "application/json")
                        .header("X-App-Version", appVersion)
                        .header("X-App-Platform", "android")
                        .header("X-App-Mode", mode.header)
                        .header("Accept-Language", language())
                    token()?.let { request.header("Authorization", "Bearer $it") }
                    chain.proceed(request.build())
                }
                // Demo: answered on the phone by DemoServer, never sent over the network.
                .apply { if (normalizeBaseUrl(baseUrl) == DEMO_BASE_URL) addInterceptor(DemoServer.interceptor) }
                .build(),
        )
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(S::class.java)

    /** Runs one call and sorts the answer into [ApiResult]. */
    internal suspend fun <T> call(block: suspend () -> Response<T>): ApiResult<T> {
        val response = try {
            block()
        } catch (e: java.io.IOException) {
            return offline(e, e.describe())
        } catch (e: kotlinx.serialization.SerializationException) {
            return offline(e, "Unexpected answer from the server")
        } catch (e: IllegalArgumentException) {
            return offline(e, e.describe())
        }
        if (response.isSuccessful) {
            val body = response.body()
            @Suppress("UNCHECKED_CAST")
            return when {
                body != null -> ApiResult.Ok(response.code(), body)
                // 204 or a Unit endpoint: Retrofit gives null for an empty body.
                else -> ApiResult.Ok(response.code(), Unit as T)
            }
        }
        val raw = response.errorBody()?.use { runCatching { it.string() }.getOrNull() }
        val error = raw?.let { runCatching { json.decodeFromString<ApiError>(it) }.getOrNull() }
        return ApiResult.Failed(response.code(), error, raw)
    }

    /** Logged (tag TotoApi) so "could not reach" can be told apart in logcat; no bodies, no tokens. */
    private fun offline(e: Exception, reason: String): ApiResult.Offline {
        runCatching { android.util.Log.w("TotoApi", reason, e) }
        return ApiResult.Offline(reason)
    }

    internal fun Exception.describe() = javaClass.simpleName + (message?.let { ": $it" } ?: "")
}
