package com.eelam.tototwende.feature.bus.roster

import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.database.bus.RosterCardEntity
import com.eelam.tototwende.core.database.bus.RosterRouteEntity
import com.eelam.tototwende.core.database.bus.RosterStopEntity
import com.eelam.tototwende.core.database.bus.RosterStudentEntity
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.Roster
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.session.SessionProblem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The cached rosters (names and stops only), so taps resolve offline (notes 07 §2.6).
 * Refreshed at trip start, on a `resync_roster` push, and every 5 min while idle.
 */
@Singleton
class RosterRepository @Inject constructor(
    private val databases: BusDatabaseProvider,
    private val session: BusSession,
) {
    private val dao get() = databases.db.roster()

    /** Fetches a route's roster: a delta from the stored version when there is one. */
    suspend fun refresh(routeId: String): SessionProblem? {
        val api = session.api() ?: return SessionProblem.NOT_ENROLLED
        val since = dao.route(routeId)?.version
        return when (val result = api.roster(routeId, since)) {
            is ApiResult.Ok -> {
                apply(result.body, System.currentTimeMillis())
                null
            }
            is ApiResult.Offline -> SessionProblem.OFFLINE
            is ApiResult.Failed -> session.problemOf(result)
        }
    }

    /** Refreshes every route in the current config; returns the first problem, if any. */
    suspend fun refreshAll(): SessionProblem? =
        session.config.value?.routes.orEmpty().map { refresh(it.id) }.firstOrNull { it != null }

    suspend fun apply(roster: Roster, now: Long) {
        val route = RosterRouteEntity(roster.route.id, roster.route.name, roster.route.direction, roster.version, now)
        val students = roster.students.map { it.toEntity(roster.route.id) }
        val cards = roster.students.flatMap { s -> s.cardUidHashes.map { RosterCardEntity(it.lowercase(), roster.route.id, s.id) } }
        if (roster.delta) {
            dao.merge(route, students, cards, roster.removedStudentIds, roster.removedStopIds)
        } else {
            val stops = roster.stops.map { RosterStopEntity(it.id, roster.route.id, it.name, it.sequence, it.location.lat, it.location.lng) }
            dao.replace(route, stops, students, cards)
        }
    }

    private fun com.eelam.tototwende.core.network.RosterStudent.toEntity(routeId: String) =
        RosterStudentEntity(id, routeId, firstName, lastInitial, stopId, trackable)
}
