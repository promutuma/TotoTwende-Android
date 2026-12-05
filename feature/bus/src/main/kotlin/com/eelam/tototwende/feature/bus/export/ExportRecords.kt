package com.eelam.tototwende.feature.bus.export

import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.NfcTestSessionEntity
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.database.RouteRecordingEntity
import com.eelam.tototwende.core.model.PolylineText
import com.eelam.tototwende.core.network.LatLng
import com.eelam.tototwende.core.network.isoUtc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import javax.inject.Inject

/*
 * The export file's records: everything the tablet measured, for the findings memo.
 * Richer than the upload bodies (core/network, the device API contract), which carry
 * only what the server stores; the server recomputes its own GPS score.
 */

@Serializable
internal data class DeviceInfo(
    val model: String,
    @SerialName("os_version") val osVersion: String,
    @SerialName("app_version") val appVersion: String,
)

@Serializable
internal data class GpsTestRecord(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("run_at") val runAt: String,
    @SerialName("location_label") val locationLabel: String,
    @SerialName("tester_name") val testerName: String,
    @SerialName("duration_s") val durationS: Int,
    @SerialName("threshold_m") val thresholdM: Double,
    val samples: Int,
    @SerialName("accuracy_p50_m") val accuracyP50M: Double?,
    @SerialName("accuracy_p95_m") val accuracyP95M: Double?,
    @SerialName("accuracy_max_m") val accuracyMaxM: Double?,
    val reference: LatLng?,
    @SerialName("cep50_m") val cep50M: Double?,
    @SerialName("cep95_m") val cep95M: Double?,
    @SerialName("offset_max_m") val offsetMaxM: Double?,
    /** "pass" or "fail". */
    val result: String,
    @SerialName("fail_reasons") val failReasons: List<String>,
    val device: DeviceInfo,
    val fixes: List<GpsFixRecord>,
)

@Serializable
internal data class GpsFixRecord(
    val ts: String,
    val lat: Double,
    val lng: Double,
    @SerialName("accuracy_m") val accuracyM: Double?,
    @SerialName("speed_mps") val speedMps: Double?,
    val provider: String,
)

@Serializable
internal data class RouteRecordingRecord(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("route_name") val routeName: String,
    /** "am" or "pm". */
    val direction: String,
    @SerialName("recorder_name") val recorderName: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String?,
    /** "finished" or "interrupted". */
    val status: String,
    /** Douglas-Peucker shape (5 m tolerance), in driving order. */
    val shape: List<LatLng>,
    @SerialName("length_m") val lengthM: Double?,
    @SerialName("raw_points") val rawPoints: Int,
    @SerialName("shape_points") val shapePoints: Int,
    @SerialName("accuracy_p95_m") val accuracyP95M: Double?,
    @SerialName("under_5m_share") val under5mShare: Double?,
    @SerialName("offline_share") val offlineShare: Double?,
    @SerialName("longest_offline_s") val longestOfflineS: Long?,
    @SerialName("longest_offline_m") val longestOfflineM: Double?,
    val battery: BatteryRecord,
    val stops: List<RouteStopRecord>,
    /** Every 1 Hz fix with the network at that moment (connectivity map, notes §11.3). */
    val points: List<RoutePointRecord>,
    val device: DeviceInfo,
)

@Serializable
internal data class BatteryRecord(
    @SerialName("start_pct") val startPct: Int?,
    @SerialName("end_pct") val endPct: Int?,
    @SerialName("charging_seen") val chargingSeen: Boolean,
)

@Serializable
internal data class RouteStopRecord(
    val seq: Int,
    val name: String,
    @SerialName("marked_at") val markedAt: String,
    val location: LatLng,
    @SerialName("accuracy_m") val accuracyM: Double?,
    @SerialName("point_seq") val pointSeq: Int,
)

@Serializable
internal data class RoutePointRecord(
    val seq: Int,
    val ts: String,
    val lat: Double,
    val lng: Double,
    @SerialName("accuracy_m") val accuracyM: Double?,
    @SerialName("speed_mps") val speedMps: Double?,
    val heading: Double?,
    /** "none", "wifi", "cellular", "other"; null if unknown. */
    val network: String?,
    @SerialName("signal_level") val signalLevel: Int?,
    /** "2g" to "5g"; null without a SIM or on recordings before v5. */
    @SerialName("cell_generation") val cellGeneration: String?,
    @SerialName("signal_dbm") val signalDbm: Int?,
)

/**
 * NFC read test session. Test cards only, so raw UIDs are kept: they are needed to spot
 * random-UID cards. Real taps send uid_hash.
 */
@Serializable
internal data class NfcTestRecord(
    @SerialName("client_event_id") val clientEventId: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String,
    @SerialName("card_label") val cardLabel: String,
    @SerialName("tester_name") val testerName: String,
    val conditions: String,
    @SerialName("target_taps") val targetTaps: Int,
    val attempts: Int,
    @SerialName("successful_reads") val successfulReads: Int,
    @SerialName("failed_reads") val failedReads: Int,
    val missed: Int,
    @SerialName("success_rate") val successRate: Double?,
    @SerialName("unique_cards") val uniqueCards: Int,
    @SerialName("read_p50_ms") val readP50Ms: Double?,
    @SerialName("read_p95_ms") val readP95Ms: Double?,
    @SerialName("read_max_ms") val readMaxMs: Double?,
    @SerialName("rapid_repeats") val rapidRepeats: Int,
    @SerialName("random_uid_cards") val randomUidCards: Int,
    val result: String,
    @SerialName("fail_reasons") val failReasons: List<String>,
    val device: DeviceInfo,
    @SerialName("attempt_log") val attemptLog: List<NfcAttemptRecord>,
)

@Serializable
internal data class NfcAttemptRecord(
    val seq: Int,
    val at: String,
    /** "read_ok", "read_failed" or "missed". */
    val outcome: String,
    val uid: String?,
    val techs: List<String>,
    val sak: Int?,
    val atqa: String?,
    @SerialName("read_ms") val readMs: Double?,
    val error: String?,
)

/** Saved rows → export records. */
internal class ExportRecordMapper @Inject constructor(
    private val gpsDao: GpsTestDao,
    private val nfcDao: NfcTestDao,
    private val routeDao: RouteRecordingDao,
) {
    suspend fun gps(test: GpsAccuracyTestEntity) = GpsTestRecord(
        clientEventId = test.clientEventId,
        runAt = isoUtc(test.runAtEpochMillis),
        locationLabel = test.locationLabel,
        testerName = test.testerName,
        durationS = test.durationSeconds,
        thresholdM = test.thresholdM,
        samples = test.samples,
        accuracyP50M = test.accuracyP50M,
        accuracyP95M = test.accuracyP95M,
        accuracyMaxM = test.accuracyMaxM,
        reference = if (test.referenceLat != null && test.referenceLng != null) {
            LatLng.of(test.referenceLat!!, test.referenceLng!!)
        } else {
            null
        },
        cep50M = test.cep50M,
        cep95M = test.cep95M,
        offsetMaxM = test.offsetMaxM,
        result = test.result,
        failReasons = test.failReasons.splitList(),
        device = DeviceInfo(test.deviceModel, test.osVersion, test.appVersion),
        fixes = gpsDao.samplesFor(test.clientEventId).map {
            val p = LatLng.of(it.lat, it.lng)
            GpsFixRecord(isoUtc(it.timeEpochMillis), p.lat, p.lng, it.accuracyM, it.speedMps, it.provider)
        },
    )

    suspend fun route(rec: RouteRecordingEntity) = RouteRecordingRecord(
        clientEventId = rec.clientEventId,
        routeName = rec.routeName,
        direction = rec.direction,
        recorderName = rec.recorderName,
        startedAt = isoUtc(rec.startedAtEpochMillis),
        endedAt = rec.endedAtEpochMillis?.let(::isoUtc),
        status = rec.status,
        shape = rec.simplifiedPolyline?.let(PolylineText::decode).orEmpty().map { LatLng.of(it.lat, it.lng) },
        lengthM = rec.lengthM,
        rawPoints = rec.rawPoints,
        shapePoints = rec.shapePoints,
        accuracyP95M = rec.accuracyP95M,
        under5mShare = rec.underTargetShare,
        offlineShare = rec.offlineShare,
        longestOfflineS = rec.longestOfflineMillis?.let { it / 1_000 },
        longestOfflineM = rec.longestOfflineM,
        battery = BatteryRecord(rec.batteryStartPct, rec.batteryEndPct, rec.chargingSeen),
        stops = routeDao.stopsFor(rec.clientEventId).map {
            RouteStopRecord(it.seq, it.name, isoUtc(it.markedAtEpochMillis), LatLng.of(it.lat, it.lng), it.accuracyM, it.pointSeq)
        },
        points = routeDao.pointsFor(rec.clientEventId).map {
            val p = LatLng.of(it.lat, it.lng)
            RoutePointRecord(
                seq = it.seq,
                ts = isoUtc(it.timeEpochMillis),
                lat = p.lat,
                lng = p.lng,
                accuracyM = it.accuracyM,
                speedMps = it.speedMps,
                heading = it.bearingDeg,
                network = it.network?.lowercase(),
                signalLevel = it.signalLevel,
                cellGeneration = it.cellGeneration,
                signalDbm = it.signalDbm,
            )
        },
        device = DeviceInfo(rec.deviceModel, rec.osVersion, rec.appVersion),
    )

    suspend fun nfc(session: NfcTestSessionEntity) = NfcTestRecord(
        clientEventId = session.clientEventId,
        startedAt = isoUtc(session.startedAtEpochMillis),
        endedAt = isoUtc(session.endedAtEpochMillis),
        cardLabel = session.cardLabel,
        testerName = session.testerName,
        conditions = session.conditions,
        targetTaps = session.targetTaps,
        attempts = session.attempts,
        successfulReads = session.successfulReads,
        failedReads = session.failedReads,
        missed = session.missed,
        successRate = session.successRate,
        uniqueCards = session.uniqueCards,
        readP50Ms = session.readP50Millis,
        readP95Ms = session.readP95Millis,
        readMaxMs = session.readMaxMillis,
        rapidRepeats = session.rapidRepeats,
        randomUidCards = session.randomUidCards,
        result = session.result,
        failReasons = session.failReasons.splitList(),
        device = DeviceInfo(session.deviceModel, session.osVersion, session.appVersion),
        attemptLog = nfcDao.attemptsFor(session.clientEventId).map {
            NfcAttemptRecord(
                seq = it.seq,
                at = isoUtc(it.atEpochMillis),
                outcome = it.outcome,
                uid = it.uidHex,
                techs = it.techs.splitList(),
                sak = it.sak,
                atqa = it.atqaHex,
                readMs = it.readMillis,
                error = it.error,
            )
        },
    )

    private fun String?.splitList(): List<String> =
        this?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
}
