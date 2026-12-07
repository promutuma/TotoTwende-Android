package com.eelam.tototwende.feature.bus.trip

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.database.bus.BusTapEntity
import com.eelam.tototwende.core.database.bus.BusTripEntity
import com.eelam.tototwende.core.database.bus.BusTripEventEntity
import com.eelam.tototwende.core.database.bus.RosterStudentEntity
import com.eelam.tototwende.core.database.bus.SyncStatus
import com.eelam.tototwende.core.model.Uuid7
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.BusApi
import com.eelam.tototwende.core.network.ErrorCodes
import com.eelam.tototwende.core.network.RouteSummary
import com.eelam.tototwende.core.network.TabletHandler
import com.eelam.tototwende.core.network.Tap
import com.eelam.tototwende.feature.bus.roster.RosterRepository
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.sync.BusSyncScheduler
import com.eelam.tototwende.feature.bus.sync.BusSyncer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** How starting a trip went. */
sealed interface StartOutcome {
    /** Accepted by the server. */
    data object Started : StartOutcome

    /** No answer: the trip runs on the tablet and starts on the server when it can. */
    data object StartedOffline : StartOutcome

    data object WrongPin : StartOutcome

    /** 5 wrong PINs this hour: the handler is locked out. */
    data object HandlerLocked : StartOutcome

    /** Another trip is active on this bus (end it on the other tablet first). */
    data object OtherTripActive : StartOutcome

    data class Refused(val detail: String?) : StartOutcome

    data object Revoked : StartOutcome
}

/** What the handler sees for one tap. */
data class TapView(
    val result: LocalResult,
    val kind: TapKind?,
    /** First name and last initial; null for an unknown card. Never another child's data. */
    val name: String?,
    val stopName: String?,
    val atMillis: Long,
)

/**
 * One trip on this tablet, offline first (notes 07 §2.6): every start, tap, event and
 * end is written to the encrypted database, then queued for upload in order.
 */
@Singleton
class TripRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val databases: BusDatabaseProvider,
    private val session: BusSession,
    private val roster: RosterRepository,
    private val tracker: LocationTracker,
    private val sync: BusSyncScheduler,
    private val syncer: BusSyncer,
) {
    private val db get() = databases.db
    private var lastUid: String? = null
    private var lastUidAt = 0L

    fun observeActive(): Flow<BusTripEntity?> = db.trips().observeActive()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeTaps(): Flow<List<BusTapEntity>> = observeActive().flatMapLatest { trip ->
        trip?.let { db.taps().observeForTrip(it.id) } ?: flowOf(emptyList())
    }

    fun observeRiders(routeId: String): Flow<List<RosterStudentEntity>> = db.roster().observeStudents(routeId)

    fun observeStops(routeId: String) = db.roster().observeStops(routeId)

    suspend fun active(): BusTripEntity? = db.trips().active()

    /**
     * Starts a trip. Tries the server first (up to 10 s) so a wrong PIN is caught at once;
     * without an answer the trip starts on the tablet and syncs later (buses leave from
     * places with poor coverage).
     */
    suspend fun start(route: RouteSummary, direction: String, handler: TabletHandler, pin: String): StartOutcome {
        withTimeoutOrNull(8_000) { roster.refresh(route.id) }
        val now = System.currentTimeMillis()
        val fix = tracker.bestFix(now, withinMs = 60_000)
        val trip = BusTripEntity(
            id = Uuid7.generateString(now),
            routeId = route.id,
            routeName = route.name,
            direction = direction,
            handlerId = handler.id,
            handlerName = handler.name,
            rosterVersion = db.roster().route(route.id)?.version ?: 0,
            startedAt = now,
            startLat = fix?.lat,
            startLng = fix?.lng,
            startAccuracyM = fix?.accuracyM,
            pin = pin,
        )
        db.trips().insert(trip)

        val api = session.api()
        val result = api?.let { withTimeoutOrNull(10_000) { it.startTrip(BusSyncer.startRequest(trip)) } }
        val outcome = when (result) {
            null, is ApiResult.Offline -> StartOutcome.StartedOffline
            is ApiResult.Ok -> {
                db.trips().update(trip.copy(pin = null, startStatus = SyncStatus.SYNCED, manifestVersion = result.body.manifestVersion))
                StartOutcome.Started
            }
            is ApiResult.Failed -> when {
                BusApi.isRevoked(result) -> StartOutcome.Revoked
                result.status == 401 && result.code == ErrorCodes.PIN_INVALID -> StartOutcome.WrongPin
                result.status == 423 -> StartOutcome.HandlerLocked
                result.status == 409 && BusApi.conflictTripId(result) == trip.id -> {
                    db.trips().update(trip.copy(pin = null, startStatus = SyncStatus.SYNCED))
                    StartOutcome.Started
                }
                result.status == 409 -> StartOutcome.OtherTripActive
                result.status >= 500 || result.status == 429 -> StartOutcome.StartedOffline
                else -> StartOutcome.Refused(result.error?.detail ?: "HTTP ${result.status}")
            }
        }
        when (outcome) {
            StartOutcome.Started, StartOutcome.StartedOffline -> {
                startService()
                sync.requestSync()
            }
            StartOutcome.Revoked -> {
                session.wipe(revoked = true)
            }
            else -> db.trips().delete(trip.id)
        }
        return outcome
    }

    /** One NFC read. Returns null when the same card was read in the last 3 s (debounce). */
    suspend fun tap(uidHex: String, nowMillis: Long = System.currentTimeMillis()): TapView? {
        val trip = active() ?: return null
        val key = session.config.value?.uidHashKey ?: return null
        val uidHash = UidHasher.hash(key, uidHex)
        return tapHash(trip, uidHash, nowMillis)
    }

    /** A tap by hash (debug "Simulate tap" picks a rider's card hash). */
    suspend fun tapHash(trip: BusTripEntity, uidHash: String, nowMillis: Long = System.currentTimeMillis()): TapView? {
        synchronized(this) {
            if (uidHash == lastUid && nowMillis - lastUidAt < TapRules.DEBOUNCE_MS) return null
            lastUid = uidHash
            lastUidAt = nowMillis
        }
        val rosterDao = db.roster()
        val onRoute = rosterDao.card(trip.routeId, uidHash)
        val match = when {
            onRoute != null -> CardMatch.OnRoute(onRoute.studentId, rosterDao.student(trip.routeId, onRoute.studentId)?.trackable ?: false)
            else -> rosterDao.cardAnyRoute(uidHash)?.let { CardMatch.OtherRoute(it.studentId) } ?: CardMatch.Unknown
        }
        val window = (session.config.value?.settings?.duplicateTapWindowS ?: 120) * 1000L
        val decision = TapRules.decide(match, priorTaps(trip.id), nowMillis, window)
        return record(trip, decision, Tap.SOURCE_NFC, uidHash, nowMillis)
    }

    /** Manual mark for a forgotten card (only when the school allows it). */
    suspend fun manualMark(studentId: String, nowMillis: Long = System.currentTimeMillis()): TapView? {
        val trip = active() ?: return null
        if (session.config.value?.settings?.manualTapAllowed != true) return null
        return record(trip, TapRules.manual(studentId, priorTaps(trip.id)), Tap.SOURCE_MANUAL, null, nowMillis)
    }

    private suspend fun record(trip: BusTripEntity, decision: TapDecision, source: String, uidHash: String?, now: Long): TapView {
        val fix = tracker.bestFix(now)
        db.taps().insert(
            BusTapEntity(
                clientEventId = Uuid7.generateString(now),
                tripId = trip.id,
                source = source,
                uidHash = uidHash,
                studentId = decision.studentId,
                kind = decision.kind?.wire,
                deviceTime = now,
                gpsTime = fix?.timeEpochMillis,
                lat = fix?.lat,
                lng = fix?.lng,
                accuracyM = fix?.accuracyM,
                localResult = decision.result.wire,
            ),
        )
        sync.requestSync()
        val student = decision.studentId?.let { db.roster().student(trip.routeId, it) ?: db.roster().studentAnyRoute(it) }
        val stop = student?.stopId?.let { id -> db.roster().stops(trip.routeId).firstOrNull { it.id == id }?.name }
        return TapView(
            result = decision.result,
            kind = decision.kind,
            // Unknown cards show no name; never another child's data.
            name = student?.takeIf { decision.result != LocalResult.UNKNOWN_CARD }?.let { "${it.firstName} ${it.lastInitial}." },
            stopName = stop,
            atMillis = now,
        )
    }

    suspend fun priorTaps(tripId: String): List<PriorTap> = db.taps().forTrip(tripId).map {
        PriorTap(it.studentId, TapKind.of(it.kind), LocalResult.of(it.localResult) ?: LocalResult.UNKNOWN_CARD, it.deviceTime)
    }

    /**
     * Delay, breakdown or emergency: queued, then sent at once when there is a network (the
     * school dashboard shows it). Returns the report's id, or null without a running trip.
     */
    suspend fun reportEvent(kind: String, reasonCode: String? = null): String? {
        val trip = active() ?: return null
        val now = System.currentTimeMillis()
        val fix = tracker.bestFix(now, withinMs = 60_000)
        val id = Uuid7.generateString(now)
        db.tripEvents().insert(BusTripEventEntity(id, trip.id, kind, reasonCode, null, now, fix?.lat, fix?.lng))
        sync.requestSync()
        return id
    }

    /** Ends the trip with the walkthrough; unresolved riders alert the school. */
    suspend fun end(confirmedWalkthrough: Boolean, unresolved: Collection<String>) {
        val trip = active() ?: return
        val now = System.currentTimeMillis()
        val fix = tracker.bestFix(now, withinMs = 60_000)
        db.trips().update(
            trip.copy(
                endClientEventId = Uuid7.generateString(now),
                endedAt = now,
                endLat = fix?.lat,
                endLng = fix?.lng,
                confirmedWalkthrough = confirmedWalkthrough,
                unresolvedIds = unresolved.joinToString(","),
                endStatus = SyncStatus.PENDING,
            ),
        )
        stopService()
        sync.requestSync()
        // A best-effort immediate attempt; the worker retries if this fails.
        withTimeoutOrNull(5_000) { syncer.run() }
    }

    fun startService() {
        ContextCompat.startForegroundService(context, Intent(context, TripService::class.java))
    }

    private fun stopService() {
        context.stopService(Intent(context, TripService::class.java))
        tracker.reset()
    }
}
