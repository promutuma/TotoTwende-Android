package com.eelam.tototwende.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One NFC read reliability session: one card type, one set of conditions (notes §11.3). */
@Entity(tableName = "nfc_test_sessions", indices = [Index("syncStatus")])
data class NfcTestSessionEntity(
    /** UUIDv7, generated on the device. */
    @PrimaryKey val clientEventId: String,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long,
    val cardLabel: String,
    val testerName: String,
    /** Free text: angle, speed, through a wallet or lanyard, etc. */
    val conditions: String,
    val targetTaps: Int,
    val attempts: Int,
    val successfulReads: Int,
    val failedReads: Int,
    val missed: Int,
    val successRate: Double?,
    val uniqueCards: Int,
    val readP50Millis: Double?,
    val readP95Millis: Double?,
    val readMaxMillis: Double?,
    val rapidRepeats: Int,
    val randomUidCards: Int,
    /** "pass" or "fail". */
    val result: String,
    /** Comma-separated NfcTestFailReason names; empty when passed. */
    val failReasons: String,
    val deviceModel: String,
    val osVersion: String,
    val appVersion: String,
    val syncStatus: String = SyncStatus.PENDING,
    /** Why the server rejected it, or the last upload problem; null when fine. */
    val syncError: String? = null,
)

/** Every attempt in a session, kept for the findings spreadsheet. */
@Entity(
    tableName = "nfc_test_attempts",
    primaryKeys = ["sessionId", "seq"],
    foreignKeys = [
        ForeignKey(
            entity = NfcTestSessionEntity::class,
            parentColumns = ["clientEventId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class NfcTestAttemptEntity(
    val sessionId: String,
    val seq: Int,
    val atEpochMillis: Long,
    /** "read_ok", "read_failed" or "missed". */
    val outcome: String,
    val uidHex: String?,
    val techs: String?,
    val sak: Int?,
    val atqaHex: String?,
    val readMillis: Double?,
    val error: String?,
)
