package com.eelam.tototwende.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Parent-mode bodies (contracts/openapi/api-v1.yaml: OtpRequest … ConsentState).
 * Parent responses carry no coordinates outside the live view, no staff phones (N10)
 * and no photos (N1).
 */

@Serializable
data class OtpRequest(val phone: String)

@Serializable
data class OtpRequested(@SerialName("expires_in_s") val expiresInS: Int)

@Serializable
data class OtpVerifyRequest(
    val phone: String,
    /** Six digits. */
    val code: String,
    @SerialName("device_name") val deviceName: String,
) {
    companion object {
        const val MAX_DEVICE_NAME = 100
    }
}

@Serializable
data class RefreshRequest(@SerialName("refresh_token") val refreshToken: String)

@Serializable
data class ParentTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("access_token_expires_at") val accessTokenExpiresAt: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("refresh_token_expires_at") val refreshTokenExpiresAt: String,
    val guardian: Guardian,
)

/** The signed-in guardian; only their own number, masked. */
@Serializable
data class Guardian(
    val id: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("phone_masked") val phoneMasked: String,
    val language: String,
    @SerialName("notification_prefs") val notificationPrefs: NotificationPrefs,
)

/** Non-essential push categories. Board and alight alerts are always on. */
@Serializable
data class NotificationPrefs(
    val delay: Boolean? = null,
    @SerialName("trip_status") val tripStatus: Boolean? = null,
)

@Serializable
data class School(
    val id: String,
    val name: String,
    /** The school office line; never a driver or handler number (N10). */
    @SerialName("office_phone") val officePhone: String? = null,
)

@Serializable
data class Child(
    @SerialName("student_id") val studentId: String,
    @SerialName("first_name") val firstName: String,
    val school: School,
    /** active, pending or withdrawn. */
    @SerialName("consent_status") val consentStatus: String,
    /** active, lost, inactive or none. */
    @SerialName("card_status") val cardStatus: String,
    val today: Today,
    @SerialName("trip_active") val tripActive: Boolean,
) {
    @Serializable
    data class Today(val am: String, val pm: String)

    companion object {
        const val CONSENT_ACTIVE = "active"
        const val CONSENT_PENDING = "pending"
        const val CONSENT_WITHDRAWN = "withdrawn"
        val CONSENT_STATUSES = setOf(CONSENT_ACTIVE, CONSENT_PENDING, CONSENT_WITHDRAWN)
        val CARD_STATUSES = setOf("active", "lost", "inactive", "none")

        /** ChildTripState. `no_tap_recorded` reads "No tap recorded", never "absent" (N9). */
        const val NO_TRIP = "no_trip"
        const val SCHEDULED = "scheduled"
        const val BOARDED = "boarded"
        const val ALIGHTED = "alighted"
        const val NO_TAP_RECORDED = "no_tap_recorded"
        val TRIP_STATES = setOf(NO_TRIP, SCHEDULED, BOARDED, ALIGHTED, NO_TAP_RECORDED)
    }
}

@Serializable
data class ChildList(val data: List<Child>)

/** One trip in a child's history. No coordinates, bus or staff. */
@Serializable
data class HistoryEntry(
    @SerialName("trip_id") val tripId: String,
    val date: String,
    val direction: String,
    val state: String,
    val taps: List<HistoryTap>,
) {
    @Serializable
    data class HistoryTap(
        @SerialName("event_id") val eventId: String,
        val kind: String,
        val at: String,
        val source: String,
        val delayed: Boolean,
    )
}

@Serializable
data class ChildHistory(
    val days: Int,
    val data: List<HistoryEntry>,
    @SerialName("next_cursor") val nextCursor: String?,
)

@Serializable
data class PrivacyNotice(
    val version: String,
    val lang: String,
    val title: String,
    @SerialName("body_markdown") val bodyMarkdown: String,
    @SerialName("published_at") val publishedAt: String,
)

/** Give (`accept = true`, with the notice version read) or withdraw consent. */
@Serializable
data class ConsentRequest(
    val accept: Boolean,
    @SerialName("notice_version") val noticeVersion: String? = null,
)

@Serializable
data class ConsentState(
    @SerialName("student_id") val studentId: String,
    @SerialName("consent_status") val consentStatus: String,
    @SerialName("notice_version") val noticeVersion: String?,
    val at: String,
)

/**
 * GET /parent/children/{student_id}/live: one class for both branches of ChildLive (the
 * contract branches on `trip_active`). The app reads the ETA and the child's state only;
 * it never reads the bus position (no map yet, and coordinates are kept off the phone).
 */
@Serializable
data class ChildLive(
    @SerialName("trip_active") val tripActive: Boolean,
    @SerialName("trip_id") val tripId: String? = null,
    val eta: Eta? = null,
    @SerialName("child_state") val childState: String? = null,
) {
    @Serializable
    data class Eta(
        @SerialName("stop_name") val stopName: String,
        @SerialName("eta_at") val etaAt: String,
        /** normal or low (show "around"). */
        val confidence: String,
    )

    companion object {
        const val CONFIDENCE_LOW = "low"
    }
}
