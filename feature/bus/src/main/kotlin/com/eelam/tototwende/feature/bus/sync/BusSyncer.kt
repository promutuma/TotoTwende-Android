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

/** How a sync run ended. */
enum class SyncOutcome { DONE, RETRY, NOT_ENROLLED, REVOKED }

data class SyncState(val lastRunAt: Long? = null, val lastOutcome: SyncOutcome? = null, val detail: String? = null)

/**
 * Uploads the offline queue (notes 07 §2.6). Per trip, oldest first: start, then taps,
 * then pings, then the end; a trip end is never sent before its taps. Delay, breakdown
 * and emergency events stay queued until the server's S3 endpoint exists. Server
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
        db.trips().deleteSyncedEndedBefore(dayAgo)
        return SyncOutcome.DONE to null
    }

    /** Null when the trip is done for now; otherwise why the run stops. */
    private suspend fun syncTrip(api: BusApi, initial: BusTripEntity): Pair<SyncOutcome, String?>? {
        val db = databases.db
        var trip = initial
        val now = System.currentTimeMillis()

        if (trip.startStatus == SyncStatus.PENDING) {
            when (val result = api.startTrip(startRequest(trip))) {
                is ApiResult.Ok -> trip = trip.copy(pin = null, startStatus = SyncStatus.SYNCED, manifestVersion = result.body.manifestVersion, syncError = null)
                is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
                is ApiResult.Failed -> {
                    if (BusApi.isRevoked(result)) return revoked()
                    trip = when {
                        result.status == 409 && BusApi.conflictTripId(result) == trip.id -> trip.copy(pin = null, startStatus = SyncStatus.SYNCED)
                        result.status >= 500 || result.status == 429 || result.status == 426 ->
                            return SyncOutcome.RETRY to "HTTP ${result.status}"
                        result.status == 401 && result.code == null -> return SyncOutcome.RETRY to "HTTP 401"
                        else -> trip.copy(pin = null, startStatus = SyncStatus.REJECTED, syncError = result.code ?: result.error?.detail ?: "HTTP ${result.status}")
                    }
                }
            }
            db.trips().update(trip)
        }

        if (trip.startStatus == SyncStatus.REJECTED) {
            // The server has no such trip: its taps and pings can never be stored. Keep the taps
            // (Diagnostics), mark the trip's end refused too.
            db.taps().rejectPendingForTrip(trip.id, "trip_not_started", now)
            db.pings().dropPendingForTrip(trip.id, now)
            if (trip.endStatus == SyncStatus.PENDING) db.trips().update(trip.copy(endStatus = SyncStatus.REJECTED))
            return null
        }

        while (true) {
            val taps = db.taps().pendingForTrip(trip.id, TapBatch.MAX_TAPS)
            if (taps.isEmpty()) break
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
                        location = if (it.lat != null && it.lng != null) Location.of(it.lat!!, it.lng!!) else null,
                        accuracyM = it.accuracyM,
                        localResult = it.localResult,
                    )
                },
            )
            when (val result = api.taps(body)) {
                is ApiResult.Ok -> {
                    val at = System.currentTimeMillis()
                    val byId = result.body.results.associateBy { it.clientEventId }
                    for (tap in taps) {
                        val r = byId[tap.clientEventId] ?: continue
                        val status = if (r.status == TapResult.REJECTED) SyncStatus.REJECTED else SyncStatus.SYNCED
                        db.taps().markResult(tap.clientEventId, status, r.serverResult, r.kind, r.tapId, r.reason, at)
                    }
                    if (byId.isEmpty()) return SyncOutcome.RETRY to "Empty tap results"
                }
                is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(result) -> return revoked()
                    result.status == 422 || result.status == 400 -> {
                        val at = System.currentTimeMillis()
                        taps.forEach { db.taps().markResult(it.clientEventId, SyncStatus.REJECTED, null, null, null, "invalid", at) }
                    }
                    else -> return SyncOutcome.RETRY to "HTTP ${result.status}"
                }
            }
        }

        while (true) {
            val pings = db.pings().pendingForTrip(trip.id, PingBatch.MAX_PINGS)
            if (pings.isEmpty()) break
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
                is ApiResult.Ok -> db.pings().markSynced(pings.map { it.id }, System.currentTimeMillis())
                is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(result) -> return revoked()
                    // Unknown trip or a malformed batch: these fixes can never be stored.
                    result.status == 404 || result.status == 422 || result.status == 400 ->
                        db.pings().markSynced(pings.map { it.id }, System.currentTimeMillis())
                    else -> return SyncOutcome.RETRY to "HTTP ${result.status}"
                }
            }
        }

        if (trip.endStatus == SyncStatus.PENDING) {
            val body = EndTripRequest(
                clientEventId = trip.endClientEventId ?: trip.id,
                deviceTime = isoUtc(trip.endedAt ?: now),
                location = if (trip.endLat != null && trip.endLng != null) Location.of(trip.endLat!!, trip.endLng!!) else null,
                reconciliation = EndTripRequest.Reconciliation(
                    confirmedWalkthrough = trip.confirmedWalkthrough,
                    unresolvedStudentIds = trip.unresolvedIds.split(',').filter { it.isNotBlank() },
                ),
            )
            when (val result = api.endTrip(trip.id, body)) {
                is ApiResult.Ok -> db.trips().update(trip.copy(endStatus = SyncStatus.SYNCED, syncError = null))
                is ApiResult.Offline -> return SyncOutcome.RETRY to result.reason
                is ApiResult.Failed -> when {
                    BusApi.isRevoked(result) -> return revoked()
                    result.status == 404 || result.status == 422 || result.status == 403 ->
                        db.trips().update(trip.copy(endStatus = SyncStatus.REJECTED, syncError = result.code ?: "HTTP ${result.status}"))
                    else -> return SyncOutcome.RETRY to "HTTP ${result.status}"
                }
            }
        }
        return null
    }

    private suspend fun revoked(): Pair<SyncOutcome, String?> {
        session.wipe(revoked = true)
        return SyncOutcome.REVOKED to null
    }

    companion object {
        private const val RETENTION_MS = 24 * 60 * 60 * 1000L

        fun startRequest(trip: BusTripEntity) = StartTripRequest(
            clientEventId = trip.id,
            routeId = trip.routeId,
            direction = trip.direction,
            handlerId = trip.handlerId,
            pin = trip.pin.orEmpty(),
            deviceTime = isoUtc(trip.startedAt),
            location = if (trip.startLat != null && trip.startLng != null) Location.of(trip.startLat!!, trip.startLng!!) else null,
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
