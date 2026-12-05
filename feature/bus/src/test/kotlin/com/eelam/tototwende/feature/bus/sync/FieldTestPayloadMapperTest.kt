package com.eelam.tototwende.feature.bus.sync

import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.GpsTestSampleEntity
import com.eelam.tototwende.core.database.NfcTestAttemptEntity
import com.eelam.tototwende.core.database.NfcTestSessionEntity
import com.eelam.tototwende.core.database.RoutePointEntity
import com.eelam.tototwende.core.model.Uuid7
import com.eelam.tototwende.core.network.FieldLogRequest
import com.eelam.tototwende.core.network.LatLng
import com.eelam.tototwende.core.network.RouteRecordingRequest
import com.eelam.tototwende.feature.bus.route.Direction
import com.eelam.tototwende.feature.bus.sync.FieldTestPayloadMapper.Companion.thinTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FieldTestPayloadMapperTest {
    private val start = 1_800_000_000_000L
    private val recordingId = Uuid7.generateString(start)

    private fun point(seq: Int, network: String?, generation: String? = null, dbm: Int? = null) = RoutePointEntity(
        recordingId = recordingId,
        seq = seq,
        timeEpochMillis = start + seq * 1_000L,
        lat = -1.2921234,
        lng = 36.8219456,
        accuracyM = 4.0,
        speedMps = 8.0,
        bearingDeg = 90.0,
        network = network,
        signalLevel = 3,
        cellGeneration = generation,
        signalDbm = dbm,
    )

    @Test
    fun `connectivity maps networks to the contract enum`() {
        val none = FieldTestPayloadMapper.connectivitySample(point(0, "NONE", dbm = -115))!!
        assertEquals("none", none.network)
        assertEquals(-115, none.signalDbm)

        val wifi = FieldTestPayloadMapper.connectivitySample(point(1, "WIFI", "4g", -90))!!
        assertEquals("wifi", wifi.network)
        assertNull("a cell reading is not the Wi-Fi signal", wifi.signalDbm)

        val lte = FieldTestPayloadMapper.connectivitySample(point(2, "CELLULAR", "4g", -95))!!
        assertEquals("4g", lte.network)
        assertEquals(-95, lte.signalDbm)
        assertEquals(LatLng(-1.292123, 36.821946), LatLng(lte.lat, lte.lng))
        assertEquals("2027-01-15T08:00:02Z", lte.at)
    }

    @Test
    fun `fixes on an unknown network are left out`() {
        assertNull(FieldTestPayloadMapper.connectivitySample(point(0, "CELLULAR", generation = null)))
        assertNull(FieldTestPayloadMapper.connectivitySample(point(1, "OTHER")))
        assertNull(FieldTestPayloadMapper.connectivitySample(point(2, null)))
    }

    @Test
    fun `long rides split into logs of 5000 with stable derived ids`() {
        val points = (0 until 7_200).map { point(it, "CELLULAR", "4g", -95) }
        val logs = FieldTestPayloadMapper.connectivityLogs(recordingId, start, points)
        assertEquals(listOf(5_000, 2_200), logs.map { it.connectivity!!.size })
        logs.forEach { assertEquals(FieldLogRequest.KIND_CONNECTIVITY, it.kind) }
        assertNotEquals(logs[0].clientEventId, logs[1].clientEventId)
        assertEquals(logs.map { it.clientEventId }, FieldTestPayloadMapper.connectivityLogs(recordingId, start, points).map { it.clientEventId })
        assertEquals(emptyList<FieldLogRequest>(), FieldTestPayloadMapper.connectivityLogs(recordingId, start, listOf(point(0, "OTHER"))))
    }

    @Test
    fun `route uses the simplified shape, else every point`() {
        val shape = listOf(LatLng(-1.0, 36.0), LatLng(-1.1, 36.1))
        val points = (0 until 5).map { point(it, "WIFI") }
        assertEquals(shape, FieldTestPayloadMapper.routeShape(shape, points))
        assertEquals(5, FieldTestPayloadMapper.routeShape(emptyList(), points).size)
    }

    @Test
    fun `gps samples drop fixes without accuracy and keep the known point`() {
        val test = GpsAccuracyTestEntity(
            clientEventId = Uuid7.generateString(start),
            runAtEpochMillis = start,
            locationLabel = "  School gate  ",
            testerName = "Tester",
            durationSeconds = 120,
            thresholdM = 5.0,
            samples = 3,
            accuracyP50M = 3.0,
            accuracyP95M = 4.0,
            accuracyMaxM = 4.0,
            referenceLat = -1.2921234,
            referenceLng = 36.8219456,
            cep50M = 1.0,
            cep95M = 2.0,
            offsetMaxM = 2.5,
            result = "pass",
            failReasons = "",
            deviceModel = "SM-X200",
            osVersion = "14",
            appVersion = "0.1.0",
        )
        val samples = listOf(3.0, null, 4.0).mapIndexed { i, acc ->
            GpsTestSampleEntity(test.clientEventId, i, start + i * 1_000L, -1.29, 36.82, acc, 0.0, "fused")
        }
        val request = FieldTestPayloadMapper.gpsRequest(test, samples)
        assertEquals("School gate", request.locationLabel)
        assertEquals(listOf(3.0, 4.0), request.samples.map { it.accuracyM })
        assertEquals(LatLng(-1.292123, 36.821946), request.knownPoint)
    }

    @Test
    fun `nfc attempts become reads, missed taps unsuccessful without a time`() {
        val session = NfcTestSessionEntity(
            clientEventId = Uuid7.generateString(start),
            startedAtEpochMillis = start,
            endedAtEpochMillis = start + 60_000,
            cardLabel = "NTAG215 sticker",
            testerName = "Tester",
            conditions = "",
            targetTaps = 2,
            attempts = 2,
            successfulReads = 1,
            failedReads = 0,
            missed = 1,
            successRate = 0.5,
            uniqueCards = 1,
            readP50Millis = 41.6,
            readP95Millis = 41.6,
            readMaxMillis = 41.6,
            rapidRepeats = 0,
            randomUidCards = 0,
            result = "fail",
            failReasons = "",
            deviceModel = "SM-X200",
            osVersion = "14",
            appVersion = "0.1.0",
        )
        val attempts = listOf(
            NfcTestAttemptEntity(session.clientEventId, 0, start + 1_000, "read_ok", "04A1", "NfcA", 0, "4400", 41.6, null),
            NfcTestAttemptEntity(session.clientEventId, 1, start + 2_000, "missed", null, null, null, null, null, null),
        )
        val log = FieldTestPayloadMapper.nfcLog(session, attempts)
        assertEquals(session.clientEventId, log.clientEventId)
        assertEquals(FieldLogRequest.KIND_NFC_READ, log.kind)
        val reads = log.nfcReads!!
        assertEquals(listOf(true, false), reads.map { it.success })
        assertEquals(listOf(42, null), reads.map { it.readMs })
        assertEquals("NTAG215 sticker", reads[0].cardType)
    }

    @Test
    fun `thinning keeps the ends and the limit`() {
        val values = (0 until 1_000).toList()
        val thinned = values.thinTo(600)
        assertEquals(600, thinned.size)
        assertEquals(0, thinned.first())
        assertEquals(999, thinned.last())
        assertEquals(values.take(10), values.take(10).thinTo(600))
    }

    @Test
    fun `route directions are the contract's`() {
        assertEquals(RouteRecordingRequest.DIRECTIONS, Direction.entries.map { it.code }.toSet())
    }
}
