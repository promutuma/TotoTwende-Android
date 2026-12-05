package com.eelam.tototwende.feature.bus.sync

import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.NfcTestSessionEntity
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.database.RouteRecordingEntity
import com.eelam.tototwende.core.model.PolylineText
import com.eelam.tototwende.core.network.BatteryUpload
import com.eelam.tototwende.core.network.DeviceInfo
import com.eelam.tototwende.core.network.GpsFixUpload
import com.eelam.tototwende.core.network.GpsTestUpload
import com.eelam.tototwende.core.network.LatLng
import com.eelam.tototwende.core.network.NfcAttemptUpload
import com.eelam.tototwende.core.network.NfcTestUpload
import com.eelam.tototwende.core.network.RoutePointUpload
import com.eelam.tototwende.core.network.RouteRecordingUpload
import com.eelam.tototwende.core.network.RouteStopUpload
import com.eelam.tototwende.core.network.isoUtc
import javax.inject.Inject

/** Saved rows → upload bodies. Used by both the uploader and the export file. */
internal class FieldTestPayloadMapper @Inject constructor(
    private val gpsDao: GpsTestDao,
    private val nfcDao: NfcTestDao,
    private val routeDao: RouteRecordingDao,
) {
    suspend fun gps(test: GpsAccuracyTestEntity) = GpsTestUpload(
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
            GpsFixUpload(isoUtc(it.timeEpochMillis), p.lat, p.lng, it.accuracyM, it.speedMps, it.provider)
        },
    )

    suspend fun route(rec: RouteRecordingEntity) = RouteRecordingUpload(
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
        battery = BatteryUpload(rec.batteryStartPct, rec.batteryEndPct, rec.chargingSeen),
        stops = routeDao.stopsFor(rec.clientEventId).map {
            RouteStopUpload(it.seq, it.name, isoUtc(it.markedAtEpochMillis), LatLng.of(it.lat, it.lng), it.accuracyM, it.pointSeq)
        },
        points = routeDao.pointsFor(rec.clientEventId).map {
            val p = LatLng.of(it.lat, it.lng)
            RoutePointUpload(
                seq = it.seq,
                ts = isoUtc(it.timeEpochMillis),
                lat = p.lat,
                lng = p.lng,
                accuracyM = it.accuracyM,
                speedMps = it.speedMps,
                heading = it.bearingDeg,
                network = it.network?.lowercase(),
                signalLevel = it.signalLevel,
            )
        },
        device = DeviceInfo(rec.deviceModel, rec.osVersion, rec.appVersion),
    )

    suspend fun nfc(session: NfcTestSessionEntity) = NfcTestUpload(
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
            NfcAttemptUpload(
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
