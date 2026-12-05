package com.eelam.tototwende.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface NfcTestDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: NfcTestSessionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAttempts(attempts: List<NfcTestAttemptEntity>)

    @Transaction
    suspend fun insertWithAttempts(session: NfcTestSessionEntity, attempts: List<NfcTestAttemptEntity>) {
        insertSession(session)
        insertAttempts(attempts)
    }

    @Query("SELECT * FROM nfc_test_sessions ORDER BY startedAtEpochMillis DESC")
    fun observeSessions(): Flow<List<NfcTestSessionEntity>>

    @Query("SELECT * FROM nfc_test_attempts WHERE sessionId = :sessionId ORDER BY seq")
    suspend fun attemptsFor(sessionId: String): List<NfcTestAttemptEntity>

    @Query("SELECT COUNT(*) FROM nfc_test_sessions WHERE syncStatus = 'pending'")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE nfc_test_sessions SET syncStatus = :status, syncError = :error WHERE clientEventId = :id")
    suspend fun setSyncStatus(id: String, status: String, error: String?)

    @Query("SELECT * FROM nfc_test_sessions WHERE syncStatus = 'pending' ORDER BY startedAtEpochMillis")
    suspend fun pendingSessions(): List<NfcTestSessionEntity>

    @Query("SELECT * FROM nfc_test_sessions ORDER BY startedAtEpochMillis")
    suspend fun allSessions(): List<NfcTestSessionEntity>
}
