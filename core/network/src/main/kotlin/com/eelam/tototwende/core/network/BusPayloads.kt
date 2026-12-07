package com.eelam.tototwende.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.round

/*
 * Bus-mode bodies of the device API (contracts/openapi/api-v1.yaml: DeviceConfig, Roster,
 * StartTripRequest, EndTripRequest, TapBatch, PingBatch, Heartbeat and their parts).
 * ContractDriftTest walks every class here against its schema.
 */

/** WGS84 point (schema Location). */
@Serializable
data class Location(val lat: Double, val lng: Double) {
    companion object {
        fun of(lat: Double, lng: Double) = Location(round6(lat), round6(lng))

        private fun round6(v: Double) = round(v * 1_000_000.0) / 1_000_000.0
    }
}

/** A tablet operator. Name only: no phone, no photo (N1, N10). */
@Serializable
data class TabletHandler(val id: String, val name: String)

@Serializable
data class RouteSummary(val id: String, val name: String, val direction: String)

/** GET /device/config. */
@Serializable
data class DeviceConfig(
    @SerialName("server_time") val serverTime: String,
    @SerialName("ping_interval_s") val pingIntervalS: Int,
    @SerialName("ping_upload_interval_s") val pingUploadIntervalS: Int? = null,
    @SerialName("heartbeat_interval_s") val heartbeatIntervalS: Int,
    /** Secret: hashes card UIDs on the tablet. Never logged, stored encrypted. */
    @SerialName("uid_hash_key") val uidHashKey: String,
    @SerialName("min_app_version") val minAppVersion: String,
    val settings: Settings,
    val handlers: List<TabletHandler>,
    val routes: List<RouteSummary>,
    @SerialName("feature_flags") val featureFlags: Map<String, Boolean>,
) {
    @Serializable
    data class Settings(
        @SerialName("manual_tap_allowed") val manualTapAllowed: Boolean = false,
        @SerialName("duplicate_tap_window_s") val duplicateTapWindowS: Int = 120,
        val language: String? = null,
    )
}

@Serializable
data class RosterStop(val id: String, val name: String, val sequence: Int, val location: Location)

/** Name and stop only (no photo, guardian or phone). */
@Serializable
data class RosterStudent(
    val id: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_initial") val lastInitial: String,
    @SerialName("stop_id") val stopId: String?,
    @SerialName("card_uid_hashes") val cardUidHashes: List<String>,
    /** False without consent or an active card (N4): not on the manifest. */
    val trackable: Boolean,
)

/** GET /device/roster: a full roster (`delta: false`) or a delta to merge. */
@Serializable
data class Roster(
    val version: Int,
    val delta: Boolean,
    val route: RouteSummary,
    val stops: List<RosterStop>,
    val students: List<RosterStudent>,
    val handlers: List<TabletHandler>,
    @SerialName("removed_student_ids") val removedStudentIds: List<String> = emptyList(),
    @SerialName("removed_stop_ids") val removedStopIds: List<String> = emptyList(),
)

/** POST /device/trips. The trip id is [clientEventId], so a trip can start offline. */
@Serializable
data class StartTripRequest(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("route_id") val routeId: String,
    val direction: String,
    @SerialName("handler_id") val handlerId: String,
    /** Six digits. Kept only until the start is accepted. */
    val pin: String,
    @SerialName("device_time") val deviceTime: String,
    val location: Location? = null,
    @SerialName("accuracy_m") val accuracyM: Double? = null,
    @SerialName("roster_version") val rosterVersion: Int,
)

@Serializable
data class StartTripResponse(
    @SerialName("trip_id") val tripId: String,
    @SerialName("manifest_version") val manifestVersion: Int,
    @SerialName("server_time") val serverTime: String,
)

/** 409 on POST /device/trips: another trip is active on this bus (schema TripConflictError). */
@Serializable
data class TripConflictError(
    val message: String? = null,
    val code: String? = null,
    @SerialName("trip_id") val tripId: String? = null,
)

/** POST /device/trips/{trip_id}/end, with the walkthrough reconciliation. */
@Serializable
data class EndTripRequest(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("device_time") val deviceTime: String,
    val location: Location? = null,
    val reconciliation: Reconciliation,
) {
    @Serializable
    data class Reconciliation(
        @SerialName("confirmed_walkthrough") val confirmedWalkthrough: Boolean,
        @SerialName("unresolved_student_ids") val unresolvedStudentIds: List<String>,
    )
}

@Serializable
data class EndTripResponse(
    @SerialName("trip_id") val tripId: String,
    val status: String,
    @SerialName("ended_at") val endedAt: String,
)

/** One card tap. `uid_hash` for NFC taps, `student_id` for manual ones. */
@Serializable
data class Tap(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("trip_id") val tripId: String,
    @SerialName("uid_hash") val uidHash: String? = null,
    val source: String,
    @SerialName("student_id") val studentId: String? = null,
    val kind: String? = null,
    @SerialName("device_time") val deviceTime: String,
    @SerialName("gps_time") val gpsTime: String? = null,
    val location: Location? = null,
    @SerialName("accuracy_m") val accuracyM: Double? = null,
    @SerialName("local_result") val localResult: String? = null,
) {
    companion object {
        const val SOURCE_NFC = "nfc"
        const val SOURCE_MANUAL = "manual"
        val SOURCES = setOf(SOURCE_NFC, SOURCE_MANUAL)
        const val KIND_BOARD = "board"
        const val KIND_ALIGHT = "alight"
        val KINDS = setOf(KIND_BOARD, KIND_ALIGHT)
        val RESULTS = setOf("ok", "unknown_card", "card_inactive", "wrong_route", "no_consent", "duplicate_tap")
    }
}

/** POST /device/taps: up to [MAX_TAPS], oldest first. */
@Serializable
data class TapBatch(val taps: List<Tap>) {
    companion object {
        const val MAX_TAPS = 200
    }
}

@Serializable
data class TapResult(
    @SerialName("client_event_id") val clientEventId: String,
    /** accepted, duplicate (stored earlier) or rejected (do not retry). */
    val status: String,
    @SerialName("server_result") val serverResult: String? = null,
    val kind: String? = null,
    @SerialName("tap_id") val tapId: String? = null,
    val reason: String? = null,
) {
    companion object {
        const val ACCEPTED = "accepted"
        const val DUPLICATE = "duplicate"
        const val REJECTED = "rejected"
        val STATUSES = setOf(ACCEPTED, DUPLICATE, REJECTED)
    }
}

@Serializable
data class TapBatchResult(val results: List<TapResult>)

@Serializable
data class Ping(
    val ts: String,
    val lat: Double,
    val lng: Double,
    @SerialName("accuracy_m") val accuracyM: Double,
    @SerialName("speed_mps") val speedMps: Double? = null,
    val heading: Double? = null,
    val provider: String? = null,
)

/** POST /device/pings: up to [MAX_PINGS] fixes of one trip. */
@Serializable
data class PingBatch(@SerialName("trip_id") val tripId: String, val pings: List<Ping>) {
    companion object {
        const val MAX_PINGS = 500
    }
}

/** POST /device/heartbeat, every 60 s. */
@Serializable
data class Heartbeat(
    @SerialName("battery_pct") val batteryPct: Int,
    val charging: Boolean,
    val network: String,
    @SerialName("queue_depth") val queueDepth: Int,
    @SerialName("app_version") val appVersion: String,
    @SerialName("last_fix_age_s") val lastFixAgeS: Long? = null,
    @SerialName("gps_enabled") val gpsEnabled: Boolean,
    @SerialName("nfc_enabled") val nfcEnabled: Boolean,
)

/** POST /device/trips/{trip_id}/events: delay, breakdown or emergency. No child names in [note]. */
@Serializable
data class TripEventRequest(
    @SerialName("client_event_id") val clientEventId: String,
    val kind: String,
    @SerialName("reason_code") val reasonCode: String? = null,
    val note: String? = null,
    @SerialName("device_time") val deviceTime: String,
    val location: Location? = null,
) {
    companion object {
        const val DELAY = "delay"
        const val BREAKDOWN = "breakdown"
        const val EMERGENCY = "emergency"
        val KINDS = setOf(DELAY, BREAKDOWN, EMERGENCY)
        const val MAX_NOTE = 140
    }
}

/** 201 or 200 (replay) of an idempotent device write (schema IngestAck). */
@Serializable
data class IngestAck(val status: String, val id: String)

/*
 * Card issue mode (Q21, 7 Dec 2026): the office opens a session on the dashboard Cards
 * page, a transport coordinator claims it on this tablet with their PIN, then each card
 * read goes to the office browser, where the office links it to a pupil.
 */

/** One open session; [code] is the four digits the office's Cards page shows. */
@Serializable
data class CardIssueSession(
    val id: String,
    val code: String,
    @SerialName("expires_at") val expiresAt: String,
)

/** GET /device/card-issue-sessions. */
@Serializable
data class CardIssueSessionList(val data: List<CardIssueSession>)

/** POST /device/card-issue-sessions/{session_id}/claims. */
@Serializable
data class CardIssueClaimRequest(
    @SerialName("handler_id") val handlerId: String,
    val pin: String,
)

@Serializable
data class CardIssueClaim(val status: String)

/** POST /device/card-reads. The UID goes in hex, never hashed: the office links it to a pupil. */
@Serializable
data class CardReadRequest(
    @SerialName("issue_session_id") val issueSessionId: String,
    val uid: String,
) {
    companion object {
        /** 4, 7 or 10 bytes, as the contract's pattern allows. */
        val UID_PATTERN = Regex("^[0-9A-Fa-f]{8}([0-9A-Fa-f]{6}|[0-9A-Fa-f]{12})?$")
    }
}
