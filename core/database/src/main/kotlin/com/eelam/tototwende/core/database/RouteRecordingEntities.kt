package com.eelam.tototwende.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object RecordingStatus {
    const val RECORDING = "recording"
    const val FINISHED = "finished"

    /** The app or tablet stopped mid-ride; finished later from the saved points. */
    const val INTERRUPTED = "interrupted"
}

/** A recorded route (notes §07.2.7). Becomes a route_shapes draft on the server. */
@Entity(tableName = "route_recordings", indices = [Index("status"), Index("syncStatus")])
data class RouteRecordingEntity(
    /** UUIDv7, generated on the device. */
    @PrimaryKey val clientEventId: String,
    val routeName: String,
    /** "am" or "pm". */
    val direction: String,
    val recorderName: String,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long? = null,
    val status: String = RecordingStatus.RECORDING,
    val batteryStartPct: Int? = null,
    val batteryEndPct: Int? = null,
    val rawPoints: Int = 0,
    val shapePoints: Int = 0,
    val simplifiedPoints: Int = 0,
    /** PolylineText of the Douglas-Peucker shape; null until finished. */
    val simplifiedPolyline: String? = null,
    val lengthM: Double? = null,
    val offlineShare: Double? = null,
    val longestOfflineMillis: Long? = null,
    val longestOfflineM: Double? = null,
    /** p95 of reported accuracy over the whole ride (v4). */
    val accuracyP95M: Double? = null,
    /** Share of fixes reporting accuracy under 5 m, the field-test target (v4). */
    val underTargetShare: Double? = null,
    /** Plugged in at any check during the ride: the battery result is then not judged (v4). */
    @ColumnInfo(defaultValue = "0") val chargingSeen: Boolean = false,
    val deviceModel: String,
    val osVersion: String,
    val appVersion: String,
    val syncStatus: String = SyncStatus.PENDING,
    /** Why the server rejected it, or the last upload problem; null when fine. */
    val syncError: String? = null,
)

@Entity(
    tableName = "route_points",
    primaryKeys = ["recordingId", "seq"],
    foreignKeys = [
        ForeignKey(
            entity = RouteRecordingEntity::class,
            parentColumns = ["clientEventId"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class RoutePointEntity(
    val recordingId: String,
    val seq: Int,
    val timeEpochMillis: Long,
    val lat: Double,
    val lng: Double,
    val accuracyM: Double?,
    val speedMps: Double?,
    val bearingDeg: Double?,
    /** NetworkKind name: NONE, WIFI, CELLULAR, OTHER; null if unknown. */
    val network: String?,
    /** Cellular signal level 0-4 from Android; null on Wi-Fi-only tablets. */
    val signalLevel: Int?,
    /** Radio generation the modem is camped on: "2g" to "5g"; null without a SIM (v5). */
    val cellGeneration: String? = null,
    /** Cellular signal strength in dBm (-150 to 0); null when unknown (v5). */
    val signalDbm: Int? = null,
)

/** A stop the recorder marked with "Mark stop". */
@Entity(
    tableName = "route_stop_marks",
    primaryKeys = ["recordingId", "seq"],
    foreignKeys = [
        ForeignKey(
            entity = RouteRecordingEntity::class,
            parentColumns = ["clientEventId"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class RouteStopMarkEntity(
    val recordingId: String,
    val seq: Int,
    /** Optional; the admin names stops in the dashboard when publishing the route. */
    val name: String,
    val markedAtEpochMillis: Long,
    val lat: Double,
    val lng: Double,
    val accuracyM: Double?,
    /** seq of the route point closest in time, to place the stop along the shape. */
    val pointSeq: Int,
)
