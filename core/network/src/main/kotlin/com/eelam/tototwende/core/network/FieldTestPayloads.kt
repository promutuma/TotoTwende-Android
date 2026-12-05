package com.eelam.tototwende.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import kotlin.math.round

/*
 * Field-test upload bodies (notes §04.1 conventions: snake_case, ISO-8601 UTC with Z,
 * coordinates as { lat, lng } with 6 decimals, client_event_id for idempotency).
 * The same bodies are written to the export file, so an exported file can be
 * replayed to the server later. Proposed contract: docs/field-test-upload-api.md.
 */

@Serializable
data class LatLng(val lat: Double, val lng: Double) {
    companion object {
        /** WGS84 rounded to 6 decimals (~0.1 m), as the contract requires. */
        fun of(lat: Double, lng: Double) = LatLng(round6(lat), round6(lng))

        private fun round6(v: Double) = round(v * 1_000_000.0) / 1_000_000.0
    }
}

@Serializable
data class DeviceInfo(
    val model: String,
    @SerialName("os_version") val osVersion: String,
    @SerialName("app_version") val appVersion: String,
)

@Serializable
data class GpsTestUpload(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("run_at") val runAt: String,
    @SerialName("location_label") val locationLabel: String,
    @SerialName("tester_name") val testerName: String,
    @SerialName("duration_s") val durationS: Int,
    @SerialName("threshold_m") val thresholdM: Double,
    val samples: Int,
    @SerialName("accuracy_p50_m") val accuracyP50M: Double?,
    @SerialName("accuracy_p95_m") val accuracyP95M: Double?,
    @SerialName("accuracy_max_m") val accuracyMaxM: Double?,
    val reference: LatLng?,
    @SerialName("cep50_m") val cep50M: Double?,
    @SerialName("cep95_m") val cep95M: Double?,
    @SerialName("offset_max_m") val offsetMaxM: Double?,
    /** "pass" or "fail". */
    val result: String,
    @SerialName("fail_reasons") val failReasons: List<String>,
    val device: DeviceInfo,
    val fixes: List<GpsFixUpload>,
)

@Serializable
data class GpsFixUpload(
    val ts: String,
    val lat: Double,
    val lng: Double,
    @SerialName("accuracy_m") val accuracyM: Double?,
    @SerialName("speed_mps") val speedMps: Double?,
    val provider: String,
)

@Serializable
data class RouteRecordingUpload(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("route_name") val routeName: String,
    /** "am" or "pm". */
    val direction: String,
    @SerialName("recorder_name") val recorderName: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String?,
    /** "finished" or "interrupted". */
    val status: String,
    /** Douglas-Peucker shape (5 m tolerance), in driving order. */
    val shape: List<LatLng>,
    @SerialName("length_m") val lengthM: Double?,
    @SerialName("raw_points") val rawPoints: Int,
    @SerialName("shape_points") val shapePoints: Int,
    @SerialName("accuracy_p95_m") val accuracyP95M: Double?,
    @SerialName("under_5m_share") val under5mShare: Double?,
    @SerialName("offline_share") val offlineShare: Double?,
    @SerialName("longest_offline_s") val longestOfflineS: Long?,
    @SerialName("longest_offline_m") val longestOfflineM: Double?,
    val battery: BatteryUpload,
    val stops: List<RouteStopUpload>,
    /** Every 1 Hz fix with the network at that moment (connectivity map, notes §11.3). */
    val points: List<RoutePointUpload>,
    val device: DeviceInfo,
)

@Serializable
data class BatteryUpload(
    @SerialName("start_pct") val startPct: Int?,
    @SerialName("end_pct") val endPct: Int?,
    @SerialName("charging_seen") val chargingSeen: Boolean,
)

@Serializable
data class RouteStopUpload(
    val seq: Int,
    val name: String,
    @SerialName("marked_at") val markedAt: String,
    val location: LatLng,
    @SerialName("accuracy_m") val accuracyM: Double?,
    @SerialName("point_seq") val pointSeq: Int,
)

@Serializable
data class RoutePointUpload(
    val seq: Int,
    val ts: String,
    val lat: Double,
    val lng: Double,
    @SerialName("accuracy_m") val accuracyM: Double?,
    @SerialName("speed_mps") val speedMps: Double?,
    val heading: Double?,
    /** "none", "wifi", "cellular", "other"; null if unknown. */
    val network: String?,
    @SerialName("signal_level") val signalLevel: Int?,
)

/**
 * NFC read test session. Not in the v1 contract yet (notes §11.3 sends NFC results to
 * a spreadsheet); proposed as POST /api/v1/device/nfc-tests. Test cards only, so raw
 * UIDs are sent: they are needed to spot random-UID cards. Real taps send uid_hash.
 */
@Serializable
data class NfcTestUpload(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String,
    @SerialName("card_label") val cardLabel: String,
    @SerialName("tester_name") val testerName: String,
    val conditions: String,
    @SerialName("target_taps") val targetTaps: Int,
    val attempts: Int,
    @SerialName("successful_reads") val successfulReads: Int,
    @SerialName("failed_reads") val failedReads: Int,
    val missed: Int,
    @SerialName("success_rate") val successRate: Double?,
    @SerialName("unique_cards") val uniqueCards: Int,
    @SerialName("read_p50_ms") val readP50Ms: Double?,
    @SerialName("read_p95_ms") val readP95Ms: Double?,
    @SerialName("read_max_ms") val readMaxMs: Double?,
    @SerialName("rapid_repeats") val rapidRepeats: Int,
    @SerialName("random_uid_cards") val randomUidCards: Int,
    val result: String,
    @SerialName("fail_reasons") val failReasons: List<String>,
    val device: DeviceInfo,
    @SerialName("attempt_log") val attemptLog: List<NfcAttemptUpload>,
)

@Serializable
data class NfcAttemptUpload(
    val seq: Int,
    val at: String,
    /** "read_ok", "read_failed" or "missed". */
    val outcome: String,
    val uid: String?,
    val techs: List<String>,
    val sak: Int?,
    val atqa: String?,
    @SerialName("read_ms") val readMs: Double?,
    val error: String?,
)

/** RFC 9457 problem details (notes §04.1). */
@Serializable
data class ProblemDetails(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
    val code: String? = null,
)

/** ISO-8601 UTC with Z, e.g. 2027-01-05T06:41:02.123Z. */
fun isoUtc(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()
