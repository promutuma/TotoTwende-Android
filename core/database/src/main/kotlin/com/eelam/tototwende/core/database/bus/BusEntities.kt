package com.eelam.tototwende.core.database.bus

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Bus-mode offline queue and roster cache (notes 07 §2.6). Every event is written here
 * first with its client_event_id and status PENDING, then uploaded. Un-synced rows are
 * never deleted; synced rows go after 24 h. This database is encrypted with SQLCipher
 * because the roster holds children's names (notes 07 §1.4).
 */

/** Upload state of one queued event. */
object SyncStatus {
    const val PENDING = "pending"
    const val SYNCED = "synced"

    /** The server refused it for good (kept, shown in Diagnostics, never retried). */
    const val REJECTED = "rejected"
}

/**
 * One trip. The id is the start's client_event_id, so a trip can start offline. The
 * handler's PIN must travel with the start request, so it is kept (in this encrypted
 * database) only until the start is accepted or refused.
 */
@Entity(tableName = "bus_trips", indices = [Index("startStatus"), Index("endStatus")])
data class BusTripEntity(
    @PrimaryKey val id: String,
    val routeId: String,
    val routeName: String,
    val direction: String,
    val handlerId: String,
    val handlerName: String,
    val rosterVersion: Int,
    val startedAt: Long,
    val startLat: Double?,
    val startLng: Double?,
    val startAccuracyM: Double?,
    val pin: String?,
    val startStatus: String = SyncStatus.PENDING,
    val manifestVersion: Int? = null,
    val endClientEventId: String? = null,
    val endedAt: Long? = null,
    val endLat: Double? = null,
    val endLng: Double? = null,
    val confirmedWalkthrough: Boolean = false,
    /** Comma-separated student ids still on the bus at the end. */
    val unresolvedIds: String = "",
    /** Null while the trip runs; then PENDING, SYNCED or REJECTED. */
    val endStatus: String? = null,
    val syncError: String? = null,
)

/** One card tap (or manual mark). The tablet's result is advisory; the server decides. */
@Entity(tableName = "bus_taps", indices = [Index("tripId"), Index("syncStatus")])
data class BusTapEntity(
    @PrimaryKey val clientEventId: String,
    val tripId: String,
    /** nfc or manual. */
    val source: String,
    val uidHash: String?,
    val studentId: String?,
    /** board or alight, as the tablet guessed. */
    val kind: String?,
    val deviceTime: Long,
    val gpsTime: Long?,
    val lat: Double?,
    val lng: Double?,
    val accuracyM: Double?,
    /** What the handler saw: ok, unknown_card, card_inactive, wrong_route, no_consent, duplicate_tap. */
    val localResult: String,
    val syncStatus: String = SyncStatus.PENDING,
    val serverResult: String? = null,
    val serverKind: String? = null,
    val tapId: String? = null,
    val rejectReason: String? = null,
    val syncedAt: Long? = null,
)

/** One GPS fix during a trip. Re-sending is safe: the server ignores a (trip, ts) it has. */
@Entity(
    tableName = "bus_pings",
    indices = [Index(value = ["tripId", "ts"], unique = true), Index("synced")],
)
data class BusPingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: String,
    val ts: Long,
    val lat: Double,
    val lng: Double,
    val accuracyM: Double,
    val speedMps: Double?,
    val heading: Double?,
    val provider: String,
    val synced: Boolean = false,
    val syncedAt: Long? = null,
)

/**
 * Delay, breakdown or emergency during a trip. Queued now; the upload endpoint
 * (`POST /device/trips/{id}/events`) is planned for S3, so these stay PENDING until the
 * contract marks it implemented.
 */
@Entity(tableName = "bus_trip_events", indices = [Index("tripId")])
data class BusTripEventEntity(
    @PrimaryKey val clientEventId: String,
    val tripId: String,
    /** delay, breakdown or emergency. */
    val kind: String,
    val reasonCode: String?,
    val note: String?,
    val deviceTime: Long,
    val lat: Double?,
    val lng: Double?,
    val syncStatus: String = SyncStatus.PENDING,
)

/** A route this tablet has a roster for. */
@Entity(tableName = "roster_routes")
data class RosterRouteEntity(
    @PrimaryKey val routeId: String,
    val name: String,
    val direction: String,
    val version: Int,
    val syncedAt: Long,
)

@Entity(tableName = "roster_stops", indices = [Index("routeId")])
data class RosterStopEntity(
    @PrimaryKey val id: String,
    val routeId: String,
    val name: String,
    val sequence: Int,
    val lat: Double,
    val lng: Double,
)

/** Name and stop only: no photo, guardian or phone (N1, N10). */
@Entity(tableName = "roster_students", primaryKeys = ["routeId", "id"])
data class RosterStudentEntity(
    val id: String,
    val routeId: String,
    val firstName: String,
    val lastInitial: String,
    val stopId: String?,
    /** False without consent or an active card (N4): not on the manifest. */
    val trackable: Boolean,
)

/** HMAC of an active card's UID, for an offline lookup on tap. */
@Entity(tableName = "roster_cards", primaryKeys = ["routeId", "uidHash"], indices = [Index("uidHash")])
data class RosterCardEntity(
    val uidHash: String,
    val routeId: String,
    val studentId: String,
)
