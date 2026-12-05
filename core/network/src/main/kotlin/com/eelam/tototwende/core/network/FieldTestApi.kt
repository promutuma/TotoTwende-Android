package com.eelam.tototwende.core.network

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Device API paths (contracts/openapi/api-v1.yaml, server prefix /api/v1). */
internal interface DeviceService {
    @POST("api/v1/device/enrol")
    suspend fun enrol(@Body body: EnrolRequest): Response<EnrolResponse>

    @POST("api/v1/device/gps-tests")
    suspend fun gpsTest(@Body body: GpsTestRequest): Response<ResponseBody>

    @POST("api/v1/device/route-recordings")
    suspend fun routeRecording(@Body body: RouteRecordingRequest): Response<ResponseBody>

    @POST("api/v1/device/field-logs")
    suspend fun fieldLog(@Body body: FieldLogRequest): Response<ResponseBody>
}

/** How the server answered one upload; decides the local sync status. */
sealed interface UploadOutcome {
    /** Stored (201), or stored earlier (200 `status: duplicate`, or 409). */
    data object Accepted : UploadOutcome

    /** The server refuses this record for good (400/422); keep it, mark rejected. */
    data class Rejected(val status: Int, val code: String?, val detail: String?) : UploadOutcome

    /**
     * Token missing, unknown or revoked (401), or not allowed (403): stop the run.
     * [code] is `device_revoked` when the school removed this tablet.
     */
    data class Unauthorized(val status: Int, val code: String? = null) : UploadOutcome {
        val revoked: Boolean get() = code == DEVICE_REVOKED
    }

    /** The server has no such endpoint (404): keep pending, try again later. */
    data object EndpointMissing : UploadOutcome

    /** Network down, timeout, 5xx, 426, rate limit: keep pending, retry with backoff. */
    data class TryLater(val reason: String) : UploadOutcome

    companion object {
        const val DEVICE_REVOKED = "device_revoked"
    }
}

/** How POST /device/enrol answered. */
sealed interface EnrolOutcome {
    data class Enrolled(val response: EnrolResponse) : EnrolOutcome

    /** 422: the code is wrong, used or expired (the server does not say which). */
    data class InvalidCode(val message: String?) : EnrolOutcome

    /** 429: too many tries from this network; wait a minute. */
    data object TooManyTries : EnrolOutcome

    /** Network down, 404 (wrong address), 5xx, anything else. */
    data class Failed(val reason: String) : EnrolOutcome
}

/** Server address and the device token this tablet got when it enrolled. */
data class UploadTarget(val baseUrl: String, val token: String)

/**
 * Client for the device API's field-test endpoints. Built per upload run because the
 * server address is typed in on the tablet and can change between runs.
 */
class FieldTestApi(target: UploadTarget, appVersion: String, client: OkHttpClient = defaultClient()) {

    private val service = service(target.baseUrl, target.token, appVersion, client)

    suspend fun upload(body: GpsTestRequest): UploadOutcome = call { service.gpsTest(body) }

    suspend fun upload(body: RouteRecordingRequest): UploadOutcome = call { service.routeRecording(body) }

    suspend fun upload(body: FieldLogRequest): UploadOutcome = call { service.fieldLog(body) }

    private suspend fun call(block: suspend () -> Response<ResponseBody>): UploadOutcome {
        val response = try {
            block()
        } catch (e: java.io.IOException) {
            return UploadOutcome.TryLater(e.describe())
        }
        response.body()?.close()
        return classify(response.code(), response.apiError())
    }

    companion object {
        /** Leaves nulls out: the contract's optional fields are absent, not null. */
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

        /** Enrols this tablet with a one-time code (no token yet). */
        suspend fun enrol(
            baseUrl: String,
            body: EnrolRequest,
            appVersion: String,
            client: OkHttpClient = defaultClient(),
        ): EnrolOutcome {
            val response = try {
                service(baseUrl, token = null, appVersion, client).enrol(body)
            } catch (e: java.io.IOException) {
                return EnrolOutcome.Failed(e.describe())
            } catch (e: kotlinx.serialization.SerializationException) {
                return EnrolOutcome.Failed("Unexpected answer from the server")
            }
            val enrolled = response.body()
            return when {
                response.isSuccessful && enrolled != null -> EnrolOutcome.Enrolled(enrolled)
                response.code() == 422 -> EnrolOutcome.InvalidCode(response.apiError()?.detail)
                response.code() == 429 -> EnrolOutcome.TooManyTries
                else -> EnrolOutcome.Failed("HTTP ${response.code()}")
            }
        }

        internal fun classify(status: Int, error: ApiError?): UploadOutcome = when (status) {
            in 200..299, 409 -> UploadOutcome.Accepted
            400, 422 -> UploadOutcome.Rejected(status, error?.code, error?.detail)
            401, 403 -> UploadOutcome.Unauthorized(status, error?.code)
            404 -> UploadOutcome.EndpointMissing
            else -> UploadOutcome.TryLater("HTTP $status" + (error?.code?.let { " $it" } ?: ""))
        }

        /** Accepts "192.168.1.20:8080" or "https://host/" and returns "scheme://host/". */
        fun normalizeBaseUrl(input: String): String {
            val trimmed = input.trim()
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        private fun service(baseUrl: String, token: String?, appVersion: String, client: OkHttpClient): DeviceService =
            Retrofit.Builder()
                .baseUrl(normalizeBaseUrl(baseUrl))
                .client(
                    client.newBuilder()
                        .addInterceptor { chain ->
                            val request = chain.request().newBuilder()
                                .header("Accept", "application/json")
                                .header("X-App-Version", appVersion)
                                .header("X-App-Platform", "android")
                                .header("X-App-Mode", "bus")
                                .header("Accept-Language", if (Locale.getDefault().language == "sw") "sw" else "en")
                            if (token != null) request.header("Authorization", "Bearer $token")
                            chain.proceed(request.build())
                        }
                        .build(),
                )
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(DeviceService::class.java)

        private fun Response<*>.apiError(): ApiError? = errorBody()?.use { body ->
            runCatching { json.decodeFromString<ApiError>(body.string()) }.getOrNull()
        }

        private fun Exception.describe() = javaClass.simpleName + (message?.let { ": $it" } ?: "")
    }
}
