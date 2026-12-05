package com.eelam.tototwende.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Local upload state of any queued event (notes §07.2.6). */
object SyncStatus {
    const val PENDING = "pending"
    const val SYNCED = "synced"
    const val REJECTED = "rejected"
}

/** Mirrors the server's gps_accuracy_tests table (notes §03.3.2). */
@Entity(tableName = "gps_accuracy_tests", indices = [Index("syncStatus")])
data class GpsAccuracyTestEntity(
    /** UUIDv7, generated on the device. */
    @PrimaryKey val clientEventId: String,
    val runAtEpochMillis: Long,
    val locationLabel: String,
    val testerName: String,
    val durationSeconds: Int,
    val thresholdM: Double,
    val samples: Int,
    val accuracyP50M: Double?,
    val accuracyP95M: Double?,
    val accuracyMaxM: Double?,
    val referenceLat: Double?,
    val referenceLng: Double?,
    val cep50M: Double?,
    val cep95M: Double?,
    val offsetMaxM: Double?,
    /** "pass" or "fail". */
    val result: String,
    /** Comma-separated GpsTestFailReason names; empty when passed. */
    val failReasons: String,
    val deviceModel: String,
    val osVersion: String,
    val appVersion: String,
    val syncStatus: String = SyncStatus.PENDING,
    /** Why the server rejected it, or the last upload problem; null when fine. */
    val syncError: String? = null,
)

/** Raw 1 Hz fixes behind a test, kept so the field-test report can show real numbers. */
@Entity(
    tableName = "gps_test_samples",
    primaryKeys = ["testId", "seq"],
    foreignKeys = [
        ForeignKey(
            entity = GpsAccuracyTestEntity::class,
            parentColumns = ["clientEventId"],
            childColumns = ["testId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class GpsTestSampleEntity(
    val testId: String,
    val seq: Int,
    val timeEpochMillis: Long,
    val lat: Double,
    val lng: Double,
    val accuracyM: Double?,
    val speedMps: Double?,
    val provider: String,
)
