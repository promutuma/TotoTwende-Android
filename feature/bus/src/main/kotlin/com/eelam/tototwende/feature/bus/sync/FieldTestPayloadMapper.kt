package com.eelam.tototwende.feature.bus.sync

import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.GpsTestSampleEntity
import com.eelam.tototwende.core.database.NfcTestAttemptEntity
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.NfcTestSessionEntity
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.database.RouteRecordingEntity
import com.eelam.tototwende.core.database.RoutePointEntity
import com.eelam.tototwende.core.model.PolylineText
import com.eelam.tototwende.core.model.Uuid7
import com.eelam.tototwende.core.network.ConnectivitySample
import com.eelam.tototwende.core.network.FieldLogRequest
import com.eelam.tototwende.core.network.GpsSample
import com.eelam.tototwende.core.network.GpsTestRequest
import com.eelam.tototwende.core.network.LatLng
import com.eelam.tototwende.core.network.NfcRead
import com.eelam.tototwende.core.network.RouteRecordingRequest
import com.eelam.tototwende.core.network.RouteRecordingStop
import com.eelam.tototwende.core.network.isoUtc
import javax.inject.Inject
import kotlin.math.roundToInt

/** A route recording and the connectivity logs that go with it. */
internal data class RouteUpload(val recording: RouteRecordingRequest, val connectivityLogs: List<FieldLogRequest>)

/**
 * Saved rows → device API request bodies (contracts/openapi/api-v1.yaml). The export
 * file keeps the full measurements (export/ExportRecords.kt); these carry what the
 * server stores.
 */
internal class FieldTestPayloadMapper @Inject constructor(
    private val gpsDao: GpsTestDao,
    private val nfcDao: NfcTestDao,
    private val routeDao: RouteRecordingDao,
) {
    suspend fun gps(test: GpsAccuracyTestEntity) =
        gpsRequest(test, gpsDao.samplesFor(test.clientEventId))

    suspend fun route(rec: RouteRecordingEntity): RouteUpload {
        val points = routeDao.pointsFor(rec.clientEventId)
        val stops = routeDao.stopsFor(rec.clientEventId)
        val shape = rec.simplifiedPolyline?.let(PolylineText::decode).orEmpty().map { LatLng.of(it.lat, it.lng) }
        return RouteUpload(
            recording = RouteRecordingRequest(
                clientEventId = rec.clientEventId,
                routeName = rec.routeName.limit(RouteRecordingRequest.MAX_TEXT),
                direction = rec.direction,
                recordedAt = isoUtc(rec.startedAtEpochMillis),
                points = routeShape(shape, points),
                stops = stops.take(RouteRecordingRequest.MAX_STOPS).map {
                    val p = LatLng.of(it.lat, it.lng)
                    RouteRecordingStop(it.name.limit(RouteRecordingRequest.MAX_TEXT), p.lat, p.lng)
                },
            ),
            connectivityLogs = connectivityLogs(rec.clientEventId, rec.startedAtEpochMillis, points),
        )
    }

    suspend fun nfc(session: NfcTestSessionEntity) =
        nfcLog(session, nfcDao.attemptsFor(session.clientEventId))

    companion object {
        /** GPS run: fixes without a reported accuracy are left out; thinned evenly to 600. */
        fun gpsRequest(test: GpsAccuracyTestEntity, samples: List<GpsTestSampleEntity>) = GpsTestRequest(
            clientEventId = test.clientEventId,
            runAt = isoUtc(test.runAtEpochMillis),
            locationLabel = test.locationLabel.limit(GpsTestRequest.MAX_TEXT),
            testerName = test.testerName.limit(GpsTestRequest.MAX_TEXT),
            knownPoint = if (test.referenceLat != null && test.referenceLng != null) {
                LatLng.of(test.referenceLat!!, test.referenceLng!!)
            } else {
                null
            },
            samples = samples
                .mapNotNull { s -> s.accuracyM?.let { LatLng.of(s.lat, s.lng) to it.coerceIn(0.0, 1000.0) } }
                .thinTo(GpsTestRequest.MAX_SAMPLES)
                .map { (p, accuracy) -> GpsSample(p.lat, p.lng, accuracy) },
        )

        /**
         * The Douglas-Peucker shape when there is one (a route shape is what the server
         * drafts), else every recorded point, thinned to the contract's 20,000.
         */
        fun routeShape(shape: List<LatLng>, points: List<RoutePointEntity>): List<LatLng> =
            shape.takeIf { it.size >= 2 }
                ?: points.map { LatLng.of(it.lat, it.lng) }.thinTo(RouteRecordingRequest.MAX_POINTS)

        /**
         * One connectivity sample per route fix, in logs of up to 5,000 (a 2 h ride at 1 Hz
         * is about 7,200 fixes). Each log's client_event_id is derived from the recording's,
         * so retries reuse it. Fixes on an unknown network (a cellular fix from before the
         * tablet recorded the generation, or "other") are left out.
         */
        fun connectivityLogs(recordingId: String, startedAtEpochMillis: Long, points: List<RoutePointEntity>): List<FieldLogRequest> =
            points.mapNotNull(::connectivitySample)
                .chunked(FieldLogRequest.MAX_ENTRIES)
                .mapIndexed { i, chunk ->
                    FieldLogRequest(
                        clientEventId = Uuid7.derive(recordingId, "connectivity/$i"),
                        kind = FieldLogRequest.KIND_CONNECTIVITY,
                        recordedAt = isoUtc(startedAtEpochMillis),
                        connectivity = chunk,
                    )
                }

        fun connectivitySample(point: RoutePointEntity): ConnectivitySample? {
            val network = when (point.network) {
                "NONE" -> ConnectivitySample.NONE
                "WIFI" -> ConnectivitySample.WIFI
                "CELLULAR" -> point.cellGeneration?.takeIf { it in ConnectivitySample.CELLULAR } ?: return null
                else -> return null
            }
            val p = LatLng.of(point.lat, point.lng)
            return ConnectivitySample(
                at = isoUtc(point.timeEpochMillis),
                lat = p.lat,
                lng = p.lng,
                network = network,
                // A cell reading next to "wifi" would read as the Wi-Fi signal: leave it out.
                signalDbm = point.signalDbm?.takeIf { network != ConnectivitySample.WIFI && it in -150..0 },
            )
        }

        /** One field log per NFC session: every attempt, missed taps as unsuccessful. */
        fun nfcLog(session: NfcTestSessionEntity, attempts: List<NfcTestAttemptEntity>): FieldLogRequest {
            val cardType = session.cardLabel.limit(NfcRead.MAX_CARD_TYPE).ifBlank { "unknown" }
            return FieldLogRequest(
                clientEventId = session.clientEventId,
                kind = FieldLogRequest.KIND_NFC_READ,
                recordedAt = isoUtc(session.startedAtEpochMillis),
                nfcReads = attempts.take(FieldLogRequest.MAX_ENTRIES).map {
                    NfcRead(
                        at = isoUtc(it.atEpochMillis),
                        cardType = cardType,
                        readMs = it.readMillis?.roundToInt()?.coerceIn(0, NfcRead.MAX_READ_MS),
                        success = it.outcome == "read_ok",
                    )
                },
            )
        }

        private fun String.limit(max: Int) = trim().take(max)

        /** Keeps at most [max] items, evenly spread, always the first and the last. */
        internal fun <T> List<T>.thinTo(max: Int): List<T> {
            if (size <= max) return this
            if (max <= 1) return take(max)
            return List(max) { i -> this[(i.toLong() * (size - 1) / (max - 1)).toInt()] }
        }
    }
}
