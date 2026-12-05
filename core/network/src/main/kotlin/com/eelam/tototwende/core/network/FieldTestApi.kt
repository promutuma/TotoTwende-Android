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

internal interface FieldTestService {
    @POST("api/v1/device/gps-tests")
    suspend fun gpsTest(@Body body: GpsTestUpload): Response<ResponseBody>

    @POST("api/v1/device/route-recordings")
    suspend fun routeRecording(@Body body: RouteRecordingUpload): Response<ResponseBody>

    @POST("api/v1/device/nfc-tests")
    suspend fun nfcTest(@Body body: NfcTestUpload): Response<ResponseBody>
}

/** How the server answered one upload; decides the local sync status. */
sealed interface UploadOutcome {
    /** Stored (2xx), or already stored earlier (409 duplicate on client_event_id). */
    data object Accepted : UploadOutcome

    /** The server refuses this record for good (400/422); keep it, mark rejected. */
    data class Rejected(val status: Int, val code: String?, val detail: String?) : UploadOutcome

    /** Token missing, wrong or expired (401/403): stop the run, fix settings. */
    data class Unauthorized(val status: Int) : UploadOutcome

    /** The server has no such endpoint yet (404): keep pending, try again later. */
    data object EndpointMissing : UploadOutcome

    /** Network down, timeout, 5xx, 426, rate limit: keep pending, retry with backoff. */
    data class TryLater(val reason: String) : UploadOutcome
}

/** Server address and field-test upload token, entered on the tablet. */
data class UploadTarget(val baseUrl: String, val token: String)

/**
 * Client for the field-test endpoints. Built per upload run because the server address
 * is typed in on the tablet and can change between runs.
 */
class FieldTestApi(target: UploadTarget, appVersion: String, client: OkHttpClient = defaultClient()) {

    private val service: FieldTestService = Retrofit.Builder()
        .baseUrl(normalizeBaseUrl(target.baseUrl))
        .client(
            client.newBuilder()
                .addInterceptor { chain ->
                    chain.proceed(
                        chain.request().newBuilder()
                            .header("Authorization", "Bearer ${target.token}")
                            .header("Accept", "application/json")
                            .header("X-App-Version", appVersion)
                            .header("X-App-Platform", "android")
                            .header("X-App-Mode", "bus")
                            .header("Accept-Language", if (Locale.getDefault().language == "sw") "sw" else "en")
                            .build(),
                    )
                }
                .build(),
        )
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(FieldTestService::class.java)

    suspend fun upload(body: GpsTestUpload): UploadOutcome = call { service.gpsTest(body) }

    suspend fun upload(body: RouteRecordingUpload): UploadOutcome = call { service.routeRecording(body) }

    suspend fun upload(body: NfcTestUpload): UploadOutcome = call { service.nfcTest(body) }

    private suspend fun call(block: suspend () -> Response<ResponseBody>): UploadOutcome {
        val response = try {
            block()
        } catch (e: java.io.IOException) {
            return UploadOutcome.TryLater(e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
        }
        response.body()?.close()
        val problem = response.errorBody()?.use { body ->
            runCatching { json.decodeFromString<ProblemDetails>(body.string()) }.getOrNull()
        }
        return classify(response.code(), problem)
    }

    companion object {
        /** Encodes nulls explicitly so every field the contract lists is present. */
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = true
        }

        internal fun classify(status: Int, problem: ProblemDetails?): UploadOutcome = when (status) {
            in 200..299, 409 -> UploadOutcome.Accepted
            400, 422 -> UploadOutcome.Rejected(status, problem?.code, problem?.detail ?: problem?.title)
            401, 403 -> UploadOutcome.Unauthorized(status)
            404 -> UploadOutcome.EndpointMissing
            else -> UploadOutcome.TryLater("HTTP $status" + (problem?.code?.let { " $it" } ?: ""))
        }

        /** Accepts "192.168.1.20:8080" or "https://host/" and returns "scheme://host/". */
        fun normalizeBaseUrl(input: String): String {
            val trimmed = input.trim()
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // Route recordings carry every 1 Hz fix: a 2 h ride is ~1 MB of JSON.
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
