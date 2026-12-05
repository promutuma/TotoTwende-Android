package com.eelam.tototwende.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface GpsTestDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTest(test: GpsAccuracyTestEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSamples(samples: List<GpsTestSampleEntity>)

    @Transaction
    suspend fun insertWithSamples(test: GpsAccuracyTestEntity, samples: List<GpsTestSampleEntity>) {
        insertTest(test)
        insertSamples(samples)
    }

    @Query("SELECT * FROM gps_accuracy_tests ORDER BY runAtEpochMillis DESC")
    fun observeTests(): Flow<List<GpsAccuracyTestEntity>>

    @Query("SELECT * FROM gps_test_samples WHERE testId = :testId ORDER BY seq")
    suspend fun samplesFor(testId: String): List<GpsTestSampleEntity>

    @Query("SELECT COUNT(*) FROM gps_accuracy_tests WHERE syncStatus = 'pending'")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE gps_accuracy_tests SET syncStatus = :status, syncError = :error WHERE clientEventId = :id")
    suspend fun setSyncStatus(id: String, status: String, error: String?)

    @Query("SELECT * FROM gps_accuracy_tests WHERE syncStatus = 'pending' ORDER BY runAtEpochMillis")
    suspend fun pendingTests(): List<GpsAccuracyTestEntity>

    @Query("SELECT * FROM gps_accuracy_tests ORDER BY runAtEpochMillis")
    suspend fun allTests(): List<GpsAccuracyTestEntity>
}
