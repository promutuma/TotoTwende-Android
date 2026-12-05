package com.eelam.tototwende.core.network

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FieldTestApiTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()

    @After fun stop() = server.shutdown()

    private fun api() = FieldTestApi(UploadTarget(server.url("/").toString(), "secret-token"), appVersion = "0.1.0")

    private val gps = GpsTestUpload(
        clientEventId = "0193f0a0-0000-7000-8000-000000000001",
        runAt = isoUtc(1_800_000_000_000),
        locationLabel = "School gate",
        testerName = "Tester",
        durationS = 120,
        thresholdM = 5.0,
        samples = 1,
        accuracyP50M = 3.0,
        accuracyP95M = 4.0,
        accuracyMaxM = 4.0,
        reference = null,
        cep50M = null,
        cep95M = null,
        offsetMaxM = null,
        result = "pass",
        failReasons = emptyList(),
        device = DeviceInfo("Samsung SM-X200", "14", "0.1.0"),
        fixes = listOf(GpsFixUpload(isoUtc(1_800_000_000_000), -1.2921, 36.8219, 3.0, 0.0, "fused")),
    )

    @Test
    fun `posts snake_case json with auth and app headers`() = runTest {
        server.enqueue(MockResponse().setResponseCode(201))
        assertEquals(UploadOutcome.Accepted, api().upload(gps))

        val request = server.takeRequest()
        assertEquals("/api/v1/device/gps-tests", request.path)
        assertEquals("Bearer secret-token", request.getHeader("Authorization"))
        assertEquals("0.1.0", request.getHeader("X-App-Version"))
        assertEquals("bus", request.getHeader("X-App-Mode"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(gps.clientEventId, body["client_event_id"]!!.jsonPrimitive.content)
        assertEquals("2027-01-15T08:00:00Z", body["run_at"]!!.jsonPrimitive.content)
        assertTrue("explicit null for missing reference", body.containsKey("reference"))
    }

    @Test
    fun `maps problem json to rejected with its code`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(422)
                .setHeader("Content-Type", "application/problem+json")
                .setBody("""{"title":"Invalid","status":422,"code":"validation_failed","detail":"samples < 1"}"""),
        )
        assertEquals(UploadOutcome.Rejected(422, "validation_failed", "samples < 1"), api().upload(gps))
    }

    @Test
    fun `duplicate means already stored`() = runTest {
        server.enqueue(MockResponse().setResponseCode(409))
        assertEquals(UploadOutcome.Accepted, api().upload(gps))
    }

    @Test
    fun `missing endpoint and server errors keep the record pending`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(UploadOutcome.EndpointMissing, api().upload(gps))
        assertTrue(api().upload(gps) is UploadOutcome.TryLater)
        assertEquals(UploadOutcome.Unauthorized(401), api().upload(gps))
    }

    @Test
    fun `normalizes typed server addresses`() {
        assertEquals("https://10.0.0.5:8080/", FieldTestApi.normalizeBaseUrl(" 10.0.0.5:8080 "))
        assertEquals("http://10.0.2.2:8000/", FieldTestApi.normalizeBaseUrl("http://10.0.2.2:8000"))
    }

    @Test
    fun `rounds coordinates to six decimals`() {
        assertEquals(LatLng(-1.292123, 36.821946), LatLng.of(-1.2921234, 36.8219456))
    }
}
