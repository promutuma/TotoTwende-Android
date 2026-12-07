package com.eelam.tototwende.feature.bus.session

import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.ConnectivitySample
import com.eelam.tototwende.core.network.Heartbeat
import com.eelam.tototwende.core.nfc.NfcReader
import com.eelam.tototwende.feature.bus.device.DeviceStatusMonitor
import com.eelam.tototwende.feature.bus.device.NetworkKind
import com.eelam.tototwende.feature.bus.di.ApplicationScope
import com.eelam.tototwende.feature.bus.roster.RosterRepository
import com.eelam.tototwende.feature.bus.sync.BusSyncScheduler
import com.eelam.tototwende.feature.bus.trip.LocationTracker
import com.eelam.tototwende.feature.bus.trip.TripRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Background work while the app is in bus mode: config at start, a heartbeat every
 * `heartbeat_interval_s` (60 s) with battery, network and queue depth, roster refresh
 * every 5 min while no trip runs, and the trip service restarted after a process death.
 */
@Singleton
class BusRuntime @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val session: BusSession,
    private val roster: RosterRepository,
    private val trips: TripRepository,
    private val databases: BusDatabaseProvider,
    private val monitor: DeviceStatusMonitor,
    private val location: LocationSource,
    private val nfc: NfcReader,
    private val tracker: LocationTracker,
    private val sync: BusSyncScheduler,
    private val appInfo: AppInfo,
) {
    private var job: Job? = null

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        sync.schedulePeriodic()
        sync.requestSync()
        job = scope.launch {
            if (trips.active() != null) trips.startService()
            session.refreshConfig()
            launch { heartbeats() }
            launch { rosters() }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        sync.cancelAll()
    }

    private suspend fun heartbeats() {
        while (scope.isActive) {
            runCatching { sendHeartbeat() }
            delay((session.config.value?.heartbeatIntervalS ?: 60).coerceAtLeast(10) * 1000L)
        }
    }

    private suspend fun rosters() {
        while (scope.isActive) {
            if (trips.active() == null) runCatching { roster.refreshAll() }
            delay(5 * 60_000L)
        }
    }

    suspend fun queueDepth(): Int {
        val db = databases.db
        return db.taps().pendingCount() + db.pings().pendingCount() + db.tripEvents().pendingCount()
    }

    private suspend fun sendHeartbeat() {
        val api = session.api() ?: return
        val battery = monitor.batteryNow()
        val lastFix = tracker.state.value.lastFix
        val body = Heartbeat(
            batteryPct = (battery?.percent ?: 0).coerceIn(0, 100),
            charging = battery?.charging ?: false,
            network = when (monitor.currentNetwork()) {
                NetworkKind.NONE -> ConnectivitySample.NONE
                NetworkKind.WIFI -> ConnectivitySample.WIFI
                else -> monitor.cellSignal()?.generation?.takeIf { it in ConnectivitySample.NETWORKS } ?: "4g"
            },
            queueDepth = queueDepth(),
            appVersion = appInfo.versionName,
            lastFixAgeS = lastFix?.let { ((System.currentTimeMillis() - it.timeEpochMillis) / 1000).coerceAtLeast(0) },
            gpsEnabled = location.isLocationEnabled(),
            nfcEnabled = nfc.isPresent() && runCatching { monitor.nfcOn() }.getOrDefault(false),
        )
        val result = api.heartbeat(body)
        if (result is ApiResult.Failed) session.problemOf(result)
    }
}
