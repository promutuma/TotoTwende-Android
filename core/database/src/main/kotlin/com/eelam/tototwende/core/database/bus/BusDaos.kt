package com.eelam.tototwende.core.database.bus

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BusTripDao {
    @Insert
    suspend fun insert(trip: BusTripEntity)

    @Update
    suspend fun update(trip: BusTripEntity)

    @Query("SELECT * FROM bus_trips WHERE id = :id")
    suspend fun get(id: String): BusTripEntity?

    /** Only for a start the server refused at once (wrong PIN): nothing else refers to it. */
    @Query("DELETE FROM bus_trips WHERE id = :id")
    suspend fun delete(id: String)

    /** The trip still running on this tablet, if any (at most one). */
    @Query("SELECT * FROM bus_trips WHERE endStatus IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun observeActive(): Flow<BusTripEntity?>

    @Query("SELECT * FROM bus_trips WHERE endStatus IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun active(): BusTripEntity?

    @Query("SELECT * FROM bus_trips WHERE id = :id")
    fun observe(id: String): Flow<BusTripEntity?>

    /** Trips with anything left to send, oldest first (upload order is per trip). */
    @Query(
        """SELECT * FROM bus_trips WHERE startStatus = 'pending' OR endStatus = 'pending'
           OR id IN (SELECT tripId FROM bus_taps WHERE syncStatus = 'pending')
           OR id IN (SELECT tripId FROM bus_pings WHERE synced = 0)
           OR id IN (SELECT tripId FROM bus_trip_events WHERE syncStatus = 'pending')
           ORDER BY startedAt""",
    )
    suspend fun withPendingWork(): List<BusTripEntity>

    @Query("SELECT * FROM bus_trips ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<BusTripEntity>>

    @Query("SELECT COUNT(*) FROM bus_trips WHERE startStatus = 'pending'")
    fun observePendingStarts(): Flow<Int>

    @Query("SELECT COUNT(*) FROM bus_trips WHERE endStatus = 'pending'")
    fun observePendingEnds(): Flow<Int>

    /** Fully synced trips that ended before [before]; their taps and pings go with them. */
    @Query("DELETE FROM bus_trips WHERE startStatus != 'pending' AND endStatus IS NOT NULL AND endStatus != 'pending' AND endedAt < :before")
    suspend fun deleteSyncedEndedBefore(before: Long): Int
}

@Dao
interface BusTapDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tap: BusTapEntity)

    @Query("SELECT * FROM bus_taps WHERE tripId = :tripId ORDER BY deviceTime")
    fun observeForTrip(tripId: String): Flow<List<BusTapEntity>>

    @Query("SELECT * FROM bus_taps WHERE tripId = :tripId ORDER BY deviceTime")
    suspend fun forTrip(tripId: String): List<BusTapEntity>

    @Query("SELECT * FROM bus_taps WHERE tripId = :tripId AND syncStatus = 'pending' ORDER BY deviceTime LIMIT :limit")
    suspend fun pendingForTrip(tripId: String, limit: Int): List<BusTapEntity>

    @Query(
        """UPDATE bus_taps SET syncStatus = :status, serverResult = :serverResult, serverKind = :serverKind,
           tapId = :tapId, rejectReason = :reason, syncedAt = :at WHERE clientEventId = :clientEventId""",
    )
    suspend fun markResult(
        clientEventId: String,
        status: String,
        serverResult: String?,
        serverKind: String?,
        tapId: String?,
        reason: String?,
        at: Long,
    )

    @Query("SELECT COUNT(*) FROM bus_taps WHERE syncStatus = 'pending'")
    fun observePending(): Flow<Int>

    @Query("SELECT COUNT(*) FROM bus_taps WHERE syncStatus = 'pending'")
    suspend fun pendingCount(): Int

    @Query("SELECT * FROM bus_taps WHERE syncStatus = 'rejected' ORDER BY deviceTime DESC LIMIT 100")
    fun observeRejected(): Flow<List<BusTapEntity>>

    @Query("DELETE FROM bus_taps WHERE syncStatus != 'pending' AND syncedAt < :before")
    suspend fun deleteSyncedBefore(before: Long): Int

    @Query("UPDATE bus_taps SET syncStatus = 'rejected', rejectReason = :reason, syncedAt = :at WHERE tripId = :tripId AND syncStatus = 'pending'")
    suspend fun rejectPendingForTrip(tripId: String, reason: String, at: Long)

    @Query("SELECT MIN(deviceTime) FROM bus_taps WHERE syncStatus = 'pending'")
    suspend fun oldestPending(): Long?
}

@Dao
interface BusPingDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(ping: BusPingEntity)

    @Query("SELECT * FROM bus_pings WHERE tripId = :tripId AND synced = 0 ORDER BY ts LIMIT :limit")
    suspend fun pendingForTrip(tripId: String, limit: Int): List<BusPingEntity>

    @Query("UPDATE bus_pings SET synced = 1, syncedAt = :at WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>, at: Long)

    @Query("SELECT COUNT(*) FROM bus_pings WHERE synced = 0")
    fun observePending(): Flow<Int>

    @Query("SELECT COUNT(*) FROM bus_pings WHERE synced = 0")
    suspend fun pendingCount(): Int

    @Query("UPDATE bus_pings SET synced = 1, syncedAt = :at WHERE tripId = :tripId AND synced = 0")
    suspend fun dropPendingForTrip(tripId: String, at: Long)

    @Query("DELETE FROM bus_pings WHERE synced = 1 AND syncedAt < :before")
    suspend fun deleteSyncedBefore(before: Long): Int
}

@Dao
interface BusTripEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: BusTripEventEntity)

    @Query("SELECT * FROM bus_trip_events WHERE tripId = :tripId ORDER BY deviceTime")
    fun observeForTrip(tripId: String): Flow<List<BusTripEventEntity>>

    @Query("SELECT COUNT(*) FROM bus_trip_events WHERE syncStatus = 'pending'")
    fun observePending(): Flow<Int>

    @Query("SELECT COUNT(*) FROM bus_trip_events WHERE syncStatus = 'pending'")
    suspend fun pendingCount(): Int

    @Query("SELECT * FROM bus_trip_events WHERE clientEventId = :id")
    fun observe(id: String): Flow<BusTripEventEntity?>

    @Query("SELECT * FROM bus_trip_events WHERE tripId = :tripId AND syncStatus = 'pending' ORDER BY deviceTime")
    suspend fun pendingForTrip(tripId: String): List<BusTripEventEntity>

    @Query("UPDATE bus_trip_events SET syncStatus = :status WHERE clientEventId = :id")
    suspend fun markStatus(id: String, status: String)

    @Query("UPDATE bus_trip_events SET syncStatus = 'rejected' WHERE tripId = :tripId AND syncStatus = 'pending'")
    suspend fun rejectPendingForTrip(tripId: String)

    @Query("DELETE FROM bus_trip_events WHERE syncStatus = 'synced' AND deviceTime < :before")
    suspend fun deleteSyncedBefore(before: Long): Int
}

@Dao
interface RosterDao {
    @Query("SELECT * FROM roster_routes WHERE routeId = :routeId")
    suspend fun route(routeId: String): RosterRouteEntity?

    @Query("SELECT * FROM roster_routes")
    fun observeRoutes(): Flow<List<RosterRouteEntity>>

    @Query("SELECT * FROM roster_students WHERE routeId = :routeId ORDER BY firstName, lastInitial")
    fun observeStudents(routeId: String): Flow<List<RosterStudentEntity>>

    @Query("SELECT * FROM roster_students WHERE routeId = :routeId ORDER BY firstName, lastInitial")
    suspend fun students(routeId: String): List<RosterStudentEntity>

    @Query("SELECT * FROM roster_stops WHERE routeId = :routeId ORDER BY sequence")
    suspend fun stops(routeId: String): List<RosterStopEntity>

    @Query("SELECT * FROM roster_stops WHERE routeId = :routeId ORDER BY sequence")
    fun observeStops(routeId: String): Flow<List<RosterStopEntity>>

    /** The card on [routeId], if it is one of that route's riders' active cards. */
    @Query("SELECT * FROM roster_cards WHERE routeId = :routeId AND uidHash = :uidHash LIMIT 1")
    suspend fun card(routeId: String, uidHash: String): RosterCardEntity?

    /** A rider's active card hashes on a route (debug "Simulate tap"). */
    @Query("SELECT uidHash FROM roster_cards WHERE routeId = :routeId AND studentId = :studentId")
    suspend fun cardsOf(routeId: String, studentId: String): List<String>

    /** The card on any route this tablet knows (for a "not on this route" result). */
    @Query("SELECT * FROM roster_cards WHERE uidHash = :uidHash LIMIT 1")
    suspend fun cardAnyRoute(uidHash: String): RosterCardEntity?

    @Query("SELECT * FROM roster_students WHERE routeId = :routeId AND id = :studentId")
    suspend fun student(routeId: String, studentId: String): RosterStudentEntity?

    @Query("SELECT * FROM roster_students WHERE id = :studentId LIMIT 1")
    suspend fun studentAnyRoute(studentId: String): RosterStudentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoute(route: RosterRouteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStops(stops: List<RosterStopEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudents(students: List<RosterStudentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCards(cards: List<RosterCardEntity>)

    @Query("DELETE FROM roster_stops WHERE routeId = :routeId")
    suspend fun deleteStops(routeId: String)

    @Query("DELETE FROM roster_students WHERE routeId = :routeId")
    suspend fun deleteStudents(routeId: String)

    @Query("DELETE FROM roster_cards WHERE routeId = :routeId")
    suspend fun deleteCards(routeId: String)

    @Query("DELETE FROM roster_students WHERE routeId = :routeId AND id IN (:ids)")
    suspend fun deleteStudents(routeId: String, ids: List<String>)

    @Query("DELETE FROM roster_cards WHERE routeId = :routeId AND studentId IN (:ids)")
    suspend fun deleteCardsOf(routeId: String, ids: List<String>)

    @Query("DELETE FROM roster_stops WHERE id IN (:ids)")
    suspend fun deleteStopsById(ids: List<String>)

    /** A full roster replaces everything stored for the route. */
    @Transaction
    suspend fun replace(
        route: RosterRouteEntity,
        stops: List<RosterStopEntity>,
        students: List<RosterStudentEntity>,
        cards: List<RosterCardEntity>,
    ) {
        deleteStops(route.routeId)
        deleteStudents(route.routeId)
        deleteCards(route.routeId)
        upsertRoute(route)
        upsertStops(stops)
        upsertStudents(students)
        upsertCards(cards)
    }

    /**
     * A delta: each changed pupil's line replaces theirs (cards included), removed pupils
     * go, stops stay unless listed as removed.
     */
    @Transaction
    suspend fun merge(
        route: RosterRouteEntity,
        changed: List<RosterStudentEntity>,
        cards: List<RosterCardEntity>,
        removedStudentIds: List<String>,
        removedStopIds: List<String>,
    ) {
        val touched = changed.map { it.id } + removedStudentIds
        if (touched.isNotEmpty()) {
            deleteCardsOf(route.routeId, touched)
            deleteStudents(route.routeId, touched)
        }
        if (removedStopIds.isNotEmpty()) deleteStopsById(removedStopIds)
        upsertRoute(route)
        upsertStudents(changed)
        upsertCards(cards)
    }
}
