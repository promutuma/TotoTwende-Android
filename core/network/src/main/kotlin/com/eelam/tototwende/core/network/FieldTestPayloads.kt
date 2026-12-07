package com.eelam.tototwende.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import kotlin.math.round

/*
 * Request and response bodies of the device API, as tototwende-web defines them in
 * contracts/openapi/api-v1.yaml (schemas GpsTestRequest, RouteRecordingRequest,
 * FieldLogRequest, EnrolRequest, EnrolResponse, Error, ValidationErrorBody).
 * snake_case, RFC 3339 UTC timestamps with Z, client_event_id for idempotency.
 * Optional fields are null and left out of the JSON (FieldTestApi.json).
 */

@Serializable
data class LatLng(val lat: Double, val lng: Double) {
    companion object {
        /** WGS84 rounded to 6 decimals (~0.1 m). */
        fun of(lat: Double, lng: Double) = LatLng(round6(lat), round6(lng))

        private fun round6(v: Double) = round(v * 1_000_000.0) / 1_000_000.0
    }
}

/** POST /device/gps-tests. The server scores the run from [samples] itself. */
@Serializable
data class GpsTestRequest(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("run_at") val runAt: String,
    /** 1 to 100 characters. */
    @SerialName("location_label") val locationLabel: String,
    /** 1 to 100 characters. */
    @SerialName("tester_name") val testerName: String,
    /** The surveyed point the tester stood on, if any. Enables CEP figures. */
    @SerialName("known_point") val knownPoint: LatLng? = null,
    /** 10 to 600 samples. */
    val samples: List<GpsSample>,
) {
    companion object {
        const val MIN_SAMPLES = 10
        const val MAX_SAMPLES = 600

        /** maxLength of location_label and tester_name. */
        const val MAX_TEXT = 100
    }
}

@Serializable
data class GpsSample(
    val lat: Double,
    val lng: Double,
    /** 0 to 1000. */
    @SerialName("accuracy_m") val accuracyM: Double,
)

/** POST /device/route-recordings. Arrives on the server as a draft route shape. */
@Serializable
data class RouteRecordingRequest(
    @SerialName("client_event_id") val clientEventId: String,
    /** 1 to 100 characters. */
    @SerialName("route_name") val routeName: String,
    /** "am" or "pm". */
    val direction: String,
    @SerialName("recorded_at") val recordedAt: String,
    /** 2 to 20,000 points in driving order. */
    val points: List<LatLng>,
    /** Up to 200. */
    val stops: List<RouteRecordingStop> = emptyList(),
) {
    companion object {
        const val MAX_POINTS = 20_000
        const val MAX_STOPS = 200

        /** maxLength of route_name and a stop's name. */
        const val MAX_TEXT = 100

        /** The Direction enum. */
        val DIRECTIONS = setOf("am", "pm")
    }
}

@Serializable
data class RouteRecordingStop(
    /** Up to 100 characters; may be empty (the admin names stops when publishing). */
    val name: String,
    val lat: Double,
    val lng: Double,
)

/** POST /device/field-logs: NFC read timings or connectivity samples. */
@Serializable
data class FieldLogRequest(
    @SerialName("client_event_id") val clientEventId: String,
    /** [KIND_NFC_READ] or [KIND_CONNECTIVITY]. */
    val kind: String,
    @SerialName("recorded_at") val recordedAt: String,
    /** Required (1 to 5000) when kind is nfc_read. */
    @SerialName("nfc_reads") val nfcReads: List<NfcRead>? = null,
    /** Required (1 to 5000) when kind is connectivity. */
    val connectivity: List<ConnectivitySample>? = null,
) {
    companion object {
        const val KIND_NFC_READ = "nfc_read"
        const val KIND_CONNECTIVITY = "connectivity"
        const val MAX_ENTRIES = 5_000
    }
}

@Serializable
data class NfcRead(
    val at: String,
    /** 1 to 40 characters, e.g. "NTAG215". */
    @SerialName("card_type") val cardType: String,
    /** 0 to 60,000; left out when the tap was missed. */
    @SerialName("read_ms") val readMs: Int? = null,
    val success: Boolean,
) {
    companion object {
        const val MAX_CARD_TYPE = 40
        const val MAX_READ_MS = 60_000
    }
}

@Serializable
data class ConnectivitySample(
    val at: String,
    val lat: Double,
    val lng: Double,
    /** none, 2g, 3g, 4g, 5g or wifi. */
    val network: String,
    /** -150 to 0; null when unknown. */
    @SerialName("signal_dbm") val signalDbm: Int? = null,
) {
    companion object {
        const val NONE = "none"
        const val WIFI = "wifi"

        /** Cellular generations, as the tablet records them ("2g" to "5g"). */
        val CELLULAR = setOf("2g", "3g", "4g", "5g")

        /** The network enum. */
        val NETWORKS = setOf(NONE, WIFI) + CELLULAR
    }
}

/** POST /device/enrol: swaps a one-time code from the school dashboard for a device token. */
@Serializable
data class EnrolRequest(
    /** The 8-character code; single use, expires after 15 minutes. */
    val code: String,
    /**
     * Up to 60 characters, shown in the dashboard's device list. Left out, the server uses
     * the name the admin gave the code, then "Bus tablet".
     */
    val label: String? = null,
    /** Up to 100 characters. */
    val model: String,
    /** Up to 30 characters. */
    @SerialName("app_version") val appVersion: String,
)

@Serializable
data class EnrolResponse(
    /** Device bearer token. Shown once. */
    val token: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("tenant_id") val tenantId: String,
)

/**
 * Error body: `{ message, code }` (Error) or `{ message, errors }` (ValidationErrorBody,
 * field name to messages). [message] is localised; branch only on [code].
 */
@Serializable
data class ApiError(
    val message: String? = null,
    val code: String? = null,
    val errors: Map<String, List<String>>? = null,
) {
    /** The most useful single line: the first field error, else the message. */
    val detail: String?
        get() = errors?.entries?.firstOrNull()?.let { (field, messages) -> messages.firstOrNull()?.let { "$field: $it" } }
            ?: message
}

/** RFC 3339 UTC with Z, e.g. 2027-01-05T06:41:02.123Z. */
fun isoUtc(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()
