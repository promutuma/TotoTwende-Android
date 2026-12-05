package com.eelam.tototwende.feature.bus.route

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.eelam.tototwende.core.database.RecordingStatus
import com.eelam.tototwende.core.database.RoutePointEntity
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.database.RouteRecordingEntity
import com.eelam.tototwende.core.database.RouteStopMarkEntity
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.model.BatteryDrain
import com.eelam.tototwende.core.model.BatteryDrainSummary
import com.eelam.tototwende.core.model.Geo
import com.eelam.tototwende.core.model.GeoPoint
import com.eelam.tototwende.core.model.LocationFix
import com.eelam.tototwende.core.model.PolylineText
import com.eelam.tototwende.core.model.RoutePoint
import com.eelam.tototwende.core.model.RouteRecordingConfig
import com.eelam.tototwende.core.model.RouteShapeSummary
import com.eelam.tototwende.core.model.RouteShapes
import com.eelam.tototwende.core.model.Uuid7
import com.eelam.tototwende.feature.bus.device.DeviceStatusMonitor
import com.eelam.tototwende.feature.bus.device.NetworkKind
import com.eelam.tototwende.feature.bus.di.ApplicationScope
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

enum class Direction(val code: String) { AM("am"), PM("pm") }

data class MarkedStop(
    val seq: Int,
    val name: String,
    val markedAtEpochMillis: Long,
    val lat: Double,
    val lng: Double,
    val accuracyM: Double?,
)

sealed interface RecorderState {
    data object Idle : RecorderState

    data class Recording(
        val recordingId: String,
        val routeName: String,
        val direction: Direction,
        val startedAtEpochMillis: Long,
        val points: Int = 0,
        /** Live estimate; the saved length is computed from the full log at the end. */
        val distanceM: Double = 0.0,
        val lastAccuracyM: Double? = null,
        val network: NetworkKind? = null,
        val stops: List<MarkedStop> = emptyList(),
        /**
         * Live line for the screen (mockup T23): the accurate fixes counted for distance,
         * thinned to at most [TRACK_LIMIT] points. Not saved; the saved shape comes from the
         * full log.
         */
        val track: List<GeoPoint> = emptyList(),
        /** Latest fix, accurate or not, for the "you are here" dot. */
        val position: GeoPoint? = null,
    ) : RecorderState

    data class Finished(
        val recordingId: String,
        val routeName: String,
        val direction: Direction,
        val interrupted: Boolean,
        val durationMillis: Long,
        val summary: RouteShapeSummary,
        val battery: BatteryDrainSummary,
        val stops: List<MarkedStop>,
    ) : RecorderState
}

enum class MarkStopResult { MARKED, NO_RECENT_FIX, NOT_RECORDING }

/** Most points kept in [RecorderState.Recording.track]; enough for a 2-hour ride on screen. */
internal const val TRACK_LIMIT = 2_000

/** Drops every second point (keeping the last) once the live line reaches [TRACK_LIMIT]. */
internal fun thinTrack(track: List<GeoPoint>): List<GeoPoint> =
    if (track.size < TRACK_LIMIT) track else track.filterIndexed { i, _ -> i % 2 == 0 || i == track.lastIndex }

/**
 * Records a route (notes §07.2.7) independently of any screen: work runs in the
 * application scope while [RouteRecorderService] keeps the process in the foreground.
 * Fixes are flushed to the database every [FLUSH_EVERY] points so a power cut loses
 * at most a few seconds of route.
 */
@Singleton
class RouteRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val locationSource: LocationSource,
    private val monitor: DeviceStatusMonitor,
    private val dao: RouteRecordingDao,
    private val appInfo: AppInfo,
    private val uploads: UploadScheduler,
) {
    private val config = RouteRecordingConfig()
    private val mutex = Mutex()
    private var job: Job? = null

    // Guarded by mutex.
    private val buffer = mutableListOf<RoutePointEntity>()
    private var nextPointSeq = 0
    private var nextStopSeq = 0
    private var lastFix: LocationFix? = null
    private var lastFixElapsedMillis = 0L
    private var lastCountedFix: LocationFix? = null

    private val _state = MutableStateFlow<RecorderState>(RecorderState.Idle)
    val state: StateFlow<RecorderState> = _state.asStateFlow()

    val recordings = dao.observeRecordings()

    fun start(routeName: String, direction: Direction, recorderName: String) {
        if (_state.value is RecorderState.Recording) return
        val startedAt = System.currentTimeMillis()
        val id = Uuid7.generateString(startedAt)
        val recording = RecorderState.Recording(id, routeName, direction, startedAt)
        _state.value = recording

        ContextCompat.startForegroundService(context, Intent(context, RouteRecorderService::class.java))

        job = scope.launch {
            mutex.withLock {
                buffer.clear()
                nextPointSeq = 0
                nextStopSeq = 0
                lastFix = null
                lastCountedFix = null
            }
            val batteryAtStart = monitor.batteryNow()
            dao.insertRecording(
                RouteRecordingEntity(
                    clientEventId = id,
                    routeName = routeName,
                    direction = direction.code,
                    recorderName = recorderName,
                    startedAtEpochMillis = startedAt,
                    batteryStartPct = batteryAtStart?.percent,
                    batteryEndPct = batteryAtStart?.percent,
                    chargingSeen = batteryAtStart?.charging == true,
                    deviceModel = appInfo.deviceModel,
                    osVersion = appInfo.osVersion,
                    appVersion = appInfo.versionName,
                ),
            )
            try {
                locationSource.fixes(config.sampleIntervalMillis).collect { fix -> onFix(recording, fix) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Location stopped (permission revoked, provider failure): keep what we have.
                finish(interrupted = true)
            }
        }
    }

    private suspend fun onFix(recording: RecorderState.Recording, fix: LocationFix) = mutex.withLock {
        // Fused location can replay a cached fix first; keep only fresh ones.
        if (fix.timeEpochMillis < recording.startedAtEpochMillis - STALE_TOLERANCE_MILLIS) return@withLock
        val network = monitor.currentNetwork()
        val cell = monitor.cellSignal()
        buffer += RoutePointEntity(
            recordingId = recording.recordingId,
            seq = nextPointSeq++,
            timeEpochMillis = fix.timeEpochMillis,
            lat = fix.lat,
            lng = fix.lng,
            accuracyM = fix.accuracyM,
            speedMps = fix.speedMps,
            bearingDeg = fix.bearingDeg,
            network = network.name,
            signalLevel = cell?.level,
            cellGeneration = cell?.generation,
            signalDbm = cell?.dbm,
        )
        lastFix = fix
        lastFixElapsedMillis = SystemClock.elapsedRealtime()

        var added = 0.0
        var counted = false
        val accuracy = fix.accuracyM
        if (accuracy != null && accuracy <= config.maxShapeAccuracyM) {
            val previous = lastCountedFix
            if (previous == null) {
                lastCountedFix = fix
                counted = true
            } else {
                val d = Geo.distanceMeters(previous.lat, previous.lng, fix.lat, fix.lng)
                // Ignore GPS jitter while standing still.
                if (d >= config.simplifyToleranceM) {
                    added = d
                    lastCountedFix = fix
                    counted = true
                }
            }
        }
        if (buffer.size >= FLUSH_EVERY) flush()
        if (nextPointSeq % BATTERY_CHECK_EVERY == 0) {
            // Kept current on the row so an interrupted ride still has a battery reading.
            monitor.batteryNow()?.let { dao.updateBattery(recording.recordingId, it.percent, it.charging) }
        }

        val current = _state.value as? RecorderState.Recording ?: return@withLock
        val here = GeoPoint(fix.lat, fix.lng)
        _state.value = current.copy(
            points = nextPointSeq,
            distanceM = current.distanceM + added,
            lastAccuracyM = accuracy,
            network = network,
            track = if (counted) thinTrack(current.track + here) else current.track,
            position = here,
        )
    }

    /** Marks a stop at the latest fix, if it is recent enough to trust. */
    suspend fun markStop(name: String): MarkStopResult = mutex.withLock {
        val current = _state.value as? RecorderState.Recording ?: return@withLock MarkStopResult.NOT_RECORDING
        val fix = lastFix
        val age = SystemClock.elapsedRealtime() - lastFixElapsedMillis
        if (fix == null || age > config.stopFixMaxAgeMillis) return@withLock MarkStopResult.NO_RECENT_FIX

        val seq = nextStopSeq++
        val markedAt = System.currentTimeMillis()
        flush() // the stop's pointSeq must exist in the table
        dao.insertStop(
            RouteStopMarkEntity(
                recordingId = current.recordingId,
                seq = seq,
                name = name.trim(),
                markedAtEpochMillis = markedAt,
                lat = fix.lat,
                lng = fix.lng,
                accuracyM = fix.accuracyM,
                pointSeq = (nextPointSeq - 1).coerceAtLeast(0),
            ),
        )
        _state.value = current.copy(stops = current.stops + MarkedStop(seq, name.trim(), markedAt, fix.lat, fix.lng, fix.accuracyM))
        MarkStopResult.MARKED
    }

    /** Ends the recording and computes the shape. Runs in the application scope. */
    fun stop() {
        if (_state.value !is RecorderState.Recording) return
        scope.launch {
            job?.cancelAndJoin()
            finish(interrupted = false)
        }
    }

    /** Back to idle after the finished summary has been seen. */
    fun acknowledge() {
        if (_state.value is RecorderState.Finished) _state.value = RecorderState.Idle
    }

    /**
     * Finishes recordings left "recording" by a crash or power loss, using the points
     * saved so far. Call once at app start, before any new recording.
     */
    fun recoverInterrupted() {
        scope.launch {
            dao.recordingsWithStatus(RecordingStatus.RECORDING).forEach { finalize(it, interrupted = true) }
        }
    }

    private suspend fun finish(interrupted: Boolean) {
        val current = _state.value as? RecorderState.Recording ?: return
        mutex.withLock { flush() }
        val entity = dao.recording(current.recordingId) ?: return
        val (saved, summary, stops) = finalize(entity, interrupted)
        _state.value = RecorderState.Finished(
            recordingId = current.recordingId,
            routeName = current.routeName,
            direction = current.direction,
            interrupted = interrupted,
            durationMillis = System.currentTimeMillis() - current.startedAtEpochMillis,
            summary = summary,
            battery = saved.batteryDrain(),
            stops = stops,
        )
    }

    private suspend fun finalize(
        entity: RouteRecordingEntity,
        interrupted: Boolean,
    ): Triple<RouteRecordingEntity, RouteShapeSummary, List<MarkedStop>> {
        val points = dao.pointsFor(entity.clientEventId)
        val summary = RouteShapes.summarize(
            points.map {
                RoutePoint(
                    timeEpochMillis = it.timeEpochMillis,
                    lat = it.lat,
                    lng = it.lng,
                    accuracyM = it.accuracyM,
                    online = it.network?.let { kind -> kind != NetworkKind.NONE.name },
                )
            },
            config,
        )
        // Re-read: the battery columns were updated during the ride.
        val latest = dao.recording(entity.clientEventId) ?: entity
        val batteryNow = if (interrupted) null else monitor.batteryNow()
        val saved = latest.copy(
            endedAtEpochMillis = if (interrupted) points.lastOrNull()?.timeEpochMillis else System.currentTimeMillis(),
            status = if (interrupted) RecordingStatus.INTERRUPTED else RecordingStatus.FINISHED,
            // Interrupted: keep the last level checked during the ride.
            batteryEndPct = batteryNow?.percent ?: latest.batteryEndPct,
            chargingSeen = latest.chargingSeen || batteryNow?.charging == true,
            rawPoints = summary.rawPoints,
            shapePoints = summary.shapePoints,
            simplifiedPoints = summary.simplified.size,
            simplifiedPolyline = PolylineText.encode(summary.simplified),
            lengthM = summary.lengthM,
            offlineShare = summary.offlineShare,
            longestOfflineMillis = summary.longestOffline?.durationMillis,
            longestOfflineM = summary.longestOffline?.distanceM,
            accuracyP95M = summary.accuracyP95M,
            underTargetShare = summary.underTargetShare,
        )
        dao.updateRecording(saved)
        uploads.requestUpload()
        val stops = dao.stopsFor(entity.clientEventId).map {
            MarkedStop(it.seq, it.name, it.markedAtEpochMillis, it.lat, it.lng, it.accuracyM)
        }
        return Triple(saved, summary, stops)
    }

    /** Caller holds [mutex]. */
    private suspend fun flush() {
        if (buffer.isEmpty()) return
        dao.insertPoints(buffer.toList())
        buffer.clear()
    }

    private companion object {
        const val FLUSH_EVERY = 5
        const val BATTERY_CHECK_EVERY = 60
        const val STALE_TOLERANCE_MILLIS = 10_000L
    }
}

/** Battery result for a saved recording (notes §11.3). */
fun RouteRecordingEntity.batteryDrain(): BatteryDrainSummary = BatteryDrain.summarize(
    startPct = batteryStartPct,
    endPct = batteryEndPct,
    durationMillis = (endedAtEpochMillis ?: startedAtEpochMillis) - startedAtEpochMillis,
    chargingSeen = chargingSeen,
)
