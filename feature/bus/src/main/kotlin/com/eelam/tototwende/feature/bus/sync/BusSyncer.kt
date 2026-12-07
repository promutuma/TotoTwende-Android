package com.eelam.tototwende.feature.bus.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.database.bus.BusTapEntity
import com.eelam.tototwende.core.database.bus.BusTripEntity
import com.eelam.tototwende.core.database.bus.SyncStatus
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.BusApi
import com.eelam.tototwende.core.network.EndTripRequest
import com.eelam.tototwende.core.network.Location
import com.eelam.tototwende.core.network.Ping
import com.eelam.tototwende.core.network.PingBatch
import com.eelam.tototwende.core.network.StartTripRequest
import com.eelam.tototwende.core.network.Tap
import com.eelam.tototwende.core.network.TapBatch
import com.eelam.tototwende.core.network.TapResult
import com.eelam.tototwende.core.network.TripEventRequest
import com.eelam.tototwende.core.network.isoUtc
import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.feature.bus.session.BusSession
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Why a sync run stops early, with a detail for Diagnostics. */
private typealias Stop = Pair<SyncOutcome, String?>

/** How a sync run ended. */
enum class SyncOutcome { DONE, RETRY, NOT_ENROLLED, REVOKED }

data class SyncState(val lastRunAt: Long? = null, val lastOutcome: SyncOutcome? = null, val detail: String? = null)

/**
 * Uploads the offline queue (notes 07 §2.6). Per trip, oldest first: start, then delay,
 * breakdown and emergency reports (so an emergency is not held up behind taps), then
 * taps, then pings, then the end; a trip end is never sent before its taps. Server
 * results update local rows; refused rows are kept (Diagnostics) and never retried.
 * Synced rows are deleted after 24 h; un-synced rows never are.
 */
@Singleton
class BusSyncer @Inject constructor(
    private val databases: BusDatabaseProvider,
    private val session: BusSession,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()

    suspend fun run(): SyncOutcome = mutex.withLock {
        val outcome = runLocked()
        _state.value = SyncState(System.currentTimeMillis(), outcome.first, outcome.second)
        outcome.first
    }

    private suspend fun runLocked(): Pair<SyncOutcome, String?> {
        val api = session.api() ?: return SyncOutcome.NOT_ENROLLED to null
        val db = databases.db
        for (trip in db.trips().withPendingWork()) {
            val step = syncTrip(api, trip)
            if (step != null) return step
        }
        val dayAgo = System.currentTimeMillis() - RETENTION_MS
        db.taps().deleteSyncedBefore(dayAgo)
        db.pings().deleteSyncedBefore(dayAgo)
        db.tripEvents().deleteSyncedBefore(dayAgo)
        db.trips().deleteSyncedEndedBefore(dayAgo)
        return SyncOutcome.DONE to null
    }

    /** Null when the trip is done for now; otherwise why the run stops. */
    private suspend fun syncTrip(api: BusApi, initial: BusTripEntity): Stop? {
        val (trip, stop) = syncStart(api, initial)
        if (stop != null) return stop
        if (trip.startStatus == SyncStatus.REJECTED) {
            dropRefusedTrip(trip)
            return null
        }
        return syncEvents(api, trip) ?: syncTaps(api, trip) ?: syncPings(api, trip) ?: syncEnd(api, trip)
    }

    /** The start, if not sent yet. Returns the trip as stored now, and why to stop, if so. */
    private suspend fun syncStart(api: BusApi, initial: BusTripEntity): Pair<BusTripEntity, Stop?> {
        if (initial.startStatus != SyncStatus.PENDING) return initial to null
        val trip = when (val result = api.startTrip(startRequest(initial))) {
            is ApiResult.Ok -> initial.copy(pin = null, startStatus = SyncStatus.SYNCED, manifestVersion = result.body.manifestVersion, syncError = null)
            is ApiResult.Offline -> return initial to (SyncOutcome.RETRY to result.reason)
            is ApiResult.Failed -> when {
                BusApi.isRevoked(result) -> return initial to revoked()
                result.status == 409 && BusApi.conflictTripId(result) == initial.id -> initial.copy(pin = null, startStatus = SyncStatus.SYNCED)
                result.status >= 500 || result.status == 429 || result.status == 426 -> return initial to (SyncOutcome.RETRY to "HTTP ${result.status}")
                result.status == 401 && result.code == null -> return initial to (SyncOutcome.RETRY to "HTTP 401")
                else -> initial.copy(pin = null, startStatus = SyncStatus.REJECTED, syncError = result.code ?: result.error?.detail ?: "HTTP ${result.status}")
            }
        }
        databases.db.trips().update(trip)
        return trip to null
    }

    /**
     * The server has no such trip: its taps, reports and pings can never be stored. Keep the
     * taps and reports (Diagnostics), mark the trip's end refused too.
     */
    private suspend fun dropRefusedTrip(trip: BusTripEntity) {
        val db = databases.db
        val now = System.currentTimeMillis()
        db.taps().rejectPendingForTrip(trip.id, "trip_not_started", now)
        db.pings().dropPendingForTrip(trip.id, now)
        db.tripEvents().rejectPendingForTrip(trip.id)
        if (trip.endStatus == SyncStatus.PENDING) db.trips().update(trip.copy(endStatus = SyncStatus.REJECTED))
    }

    /** Delay, breakdown and emergency reports, oldest first. */
    private suspend fun syncEvents(api: BusApi, trip: BusTripEntity): Stop? {
        val events = databases.db.tripEvents()
        for (event in events.pendingForTrip(trip.id)) {
            val body = TripEventRequest(
                clientEventId = event.clientEventId,
                kind = event.kind,
                reasonCode = event.reasonCode,
                note = event.note?.take(TripEventRequest.MAX_NOTE),
                deviceTime = isoUtc(event.deviceTime),
                location = locationOf(event.lat, event.lng),
            )
            when (val result = api.tripEvent(trip.id, body)) {
                is ApiResult.Ok -> events.markStatus(event.clientEventId, SyncStatus.SYNCED)
                is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(result) -> return revoked()
                    // Ended trip (409 trip_not_active), unknown trip, not this bus's, or malformed:
                    // this report can never be stored. The screen told the handler to call the office.
                    result.status in NEVER_STORED -> events.markStatus(event.clientEventId, SyncStatus.REJECTED)
                    else -> return SyncOutcome.RETRY to "HTTP ${result.status}"
                }
            }
        }
        return null
    }

    private suspend fun syncTaps(api: BusApi, trip: BusTripEntity): Stop? {
        val db = databases.db
        while (true) {
            val taps = db.taps().pendingForTrip(trip.id, TapBatch.MAX_TAPS)
            if (taps.isEmpty()) return null
            val body = TapBatch(
                taps.map {
                    Tap(
                        clientEventId = it.clientEventId,
                        tripId = it.tripId,
                        uidHash = it.uidHash,
                        source = it.source,
                        studentId = it.studentId,
                        kind = it.kind,
                        deviceTime = isoUtc(it.deviceTime),
                        gpsTime = it.gpsTime?.let(::isoUtc),
                        location = locationOf(it.lat, it.lng),
                        accuracyM = it.accuracyM,
                        localResult = it.localResult,
                    )
                },
            )
            when (val result = api.taps(body)) {
                is ApiResult.Ok -> if (!markTapResults(taps, result.body.results)) return SyncOutcome.RETRY to "Empty tap results"
                is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(result) -> return revoked()
                    // A malformed batch: these taps can never be stored (kept for Diagnostics).
                    result.status == 422 || result.status == 400 -> rejectTaps(taps, "invalid")
                    else -> return SyncOutcome.RETRY to "HTTP ${result.status}"
                }
            }
        }
    }

    private suspend fun rejectTaps(taps: List<BusTapEntity>, reason: String) {
        val at = System.currentTimeMillis()
        taps.forEach { databases.db.taps().markResult(it.clientEventId, SyncStatus.REJECTED, null, null, null, reason, at) }
    }

    /** Stores the server's result for each tap; false when it answered for none of them. */
    private suspend fun markTapResults(taps: List<BusTapEntity>, results: List<TapResult>): Boolean {
        val at = System.currentTimeMillis()
        val byId = results.associateBy { it.clientEventId }
        for (tap in taps) {
            val r = byId[tap.clientEventId] ?: continue
            val status = if (r.status == TapResult.REJECTED) SyncStatus.REJECTED else SyncStatus.SYNCED
            databases.db.taps().markResult(tap.clientEventId, status, r.serverResult, r.kind, r.tapId, r.reason, at)
        }
        return byId.isNotEmpty()
    }

    private suspend fun syncPings(api: BusApi, trip: BusTripEntity): Stop? {
        val pingDao = databases.db.pings()
        while (true) {
            val pings = pingDao.pendingForTrip(trip.id, PingBatch.MAX_PINGS)
            if (pings.isEmpty()) return null
            val body = PingBatch(
                trip.id,
                pings.map {
                    Ping(
                        ts = isoUtc(it.ts),
                        lat = Location.of(it.lat, it.lng).lat,
                        lng = Location.of(it.lat, it.lng).lng,
                        accuracyM = it.accuracyM,
                        speedMps = it.speedMps?.coerceAtLeast(0.0),
                        heading = it.heading?.takeIf { h -> h >= 0 && h < 360 },
                        provider = if (it.provider == "gps") "gps" else "fused",
                    )
                },
            )
            when (val result = api.pings(body)) {
                is ApiResult.Ok -> pingDao.markSynced(pings.map { it.id }, System.currentTimeMillis())
                is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(result) -> return revoked()
                    // Unknown trip or a malformed batch: these fixes can never be stored.
                    result.status == 404 || result.status == 422 || result.status == 400 ->
                        pingDao.markSynced(pings.map { it.id }, System.currentTimeMillis())
                    else -> return SyncOutcome.RETRY to "HTTP ${result.status}"
                }
            }
        }
    }

    private suspend fun syncEnd(api: BusApi, trip: BusTripEntity): Stop? {
        if (trip.endStatus != SyncStatus.PENDING) return null
        val body = EndTripRequest(
            clientEventId = trip.endClientEventId ?: trip.id,
            deviceTime = isoUtc(trip.endedAt ?: System.currentTimeMillis()),
            location = locationOf(trip.endLat, trip.endLng),
            reconciliation = EndTripRequest.Reconciliation(
                confirmedWalkthrough = trip.confirmedWalkthrough,
                unresolvedStudentIds = trip.unresolvedIds.split(',').filter { it.isNotBlank() },
            ),
        )
        val trips = databases.db.trips()
        when (val result = api.endTrip(trip.id, body)) {
            is ApiResult.Ok -> trips.update(trip.copy(endStatus = SyncStatus.SYNCED, syncError = null))
            is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
            is ApiResult.Failed -> when {
                BusApi.isRevoked(result) -> return revoked()
                result.status == 404 || result.status == 422 || result.status == 403 ->
                    trips.update(trip.copy(endStatus = SyncStatus.REJECTED, syncError = result.code ?: "HTTP ${result.status}"))
                else -> return SyncOutcome.RETRY to "HTTP ${result.status}"
            }
        }
        return null
    }

    private suspend fun revoked(): Stop {
        session.wipe(revoked = true)
        return SyncOutcome.REVOKED to null
    }

    companion object {
        private const val RETENTION_MS = 24 * 60 * 60 * 1000L

        /** Answers after which a report can never be stored: drop it, don't retry. */
        private val NEVER_STORED = setOf(400, 403, 404, 409, 422)

        private fun locationOf(lat: Double?, lng: Double?): Location? =
            if (lat != null && lng != null) Location.of(lat, lng) else null

        fun startRequest(trip: BusTripEntity) = StartTripRequest(
            clientEventId = trip.id,
            routeId = trip.routeId,
            direction = trip.direction,
            handlerId = trip.handlerId,
            pin = trip.pin.orEmpty(),
            deviceTime = isoUtc(trip.startedAt),
            location = locationOf(trip.startLat, trip.startLng),
            accuracyM = trip.startAccuracyM,
            rosterVersion = trip.rosterVersion,
        )
    }
}

/**
 * Queues bus sync on WorkManager: unique work `bus-sync`, any network, exponential
 * backoff from 10 s (WorkManager caps it at 5 h; runs are also requested after every tap
 * and every 10 to 30 s by the trip service), plus a 15-minute safety net.
 */
@Singleton
class BusSyncScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val modes: ModeStore,
) {
    private val workManager by lazy { WorkManager.getInstance(context) }

    fun requestSync() {
        val request = OneTimeWorkRequestBuilder<BusSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<BusSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancelAll() {
        workManager.cancelUniqueWork(WORK)
        workManager.cancelUniqueWork(PERIODIC)
    }

    val running: Flow<Boolean>
        get() = workManager.getWorkInfosForUniqueWorkFlow(WORK).map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }

    internal suspend fun inBusMode() = modes.current() == AppMode.BUS

    private companion object {
        const val WORK = "bus-sync"
        const val PERIODIC = "bus-sync-periodic"
    }
}

@HiltWorker
internal class BusSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncer: BusSyncer,
    private val scheduler: BusSyncScheduler,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!scheduler.inBusMode()) return Result.success()
        return when (syncer.run()) {
            SyncOutcome.RETRY -> Result.retry()
            else -> Result.success()
        }
    }
}
