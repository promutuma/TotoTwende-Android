package com.eelam.tototwende.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RouteRecordingDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRecording(recording: RouteRecordingEntity)

    @Update
    suspend fun updateRecording(recording: RouteRecordingEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPoints(points: List<RoutePointEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStop(stop: RouteStopMarkEntity)

    @Query("SELECT * FROM route_recordings WHERE clientEventId = :id")
    suspend fun recording(id: String): RouteRecordingEntity?

    @Query("SELECT * FROM route_recordings WHERE status = :status")
    suspend fun recordingsWithStatus(status: String): List<RouteRecordingEntity>

    @Query("SELECT * FROM route_points WHERE recordingId = :id ORDER BY seq")
    suspend fun pointsFor(id: String): List<RoutePointEntity>

    @Query("SELECT * FROM route_stop_marks WHERE recordingId = :id ORDER BY seq")
    suspend fun stopsFor(id: String): List<RouteStopMarkEntity>

    @Query("SELECT * FROM route_recordings ORDER BY startedAtEpochMillis DESC")
    fun observeRecordings(): Flow<List<RouteRecordingEntity>>

    @Query("SELECT COUNT(*) FROM route_recordings WHERE syncStatus = 'pending' AND status != 'recording'")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE route_recordings SET syncStatus = :status, syncError = :error WHERE clientEventId = :id")
    suspend fun setSyncStatus(id: String, status: String, error: String?)

    /** Finished or interrupted recordings not yet uploaded; never one still recording. */
    @Query("SELECT * FROM route_recordings WHERE syncStatus = 'pending' AND status != 'recording' ORDER BY startedAtEpochMillis")
    suspend fun pendingRecordings(): List<RouteRecordingEntity>

    @Query("SELECT * FROM route_recordings WHERE status != 'recording' ORDER BY startedAtEpochMillis")
    suspend fun completedRecordings(): List<RouteRecordingEntity>

    @Query("UPDATE route_recordings SET batteryEndPct = :pct, chargingSeen = chargingSeen OR :charging WHERE clientEventId = :id")
    suspend fun updateBattery(id: String, pct: Int?, charging: Boolean)
}
