package com.eelam.tototwende.core.network

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FieldTestApiTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()

    @After fun stop() = server.shutdown()

    private fun api() = FieldTestApi(UploadTarget(server.url("/").toString(), "secret-token"), appVersion = "0.1.0")

    private val gps = GpsTestRequest(
        clientEventId = "0193f0a0-0000-7000-8000-000000000001",
        runAt = isoUtc(1_800_000_000_000),
        locationLabel = "School gate",
        testerName = "Tester",
        samples = List(10) { GpsSample(-1.2921, 36.8219, 3.0) },
    )

    @Test
    fun `posts the contract body with auth and app headers`() = runTest {
        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"status":"accepted","id":"x","result":{}}"""))
        assertEquals(UploadOutcome.Accepted, api().upload(gps))

        val request = server.takeRequest()
        assertEquals("/api/v1/device/gps-tests", request.path)
        assertEquals("Bearer secret-token", request.getHeader("Authorization"))
        assertEquals("0.1.0", request.getHeader("X-App-Version"))
        assertEquals("android", request.getHeader("X-App-Platform"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(gps.clientEventId, body["client_event_id"]!!.jsonPrimitive.content)
        assertEquals("2027-01-15T08:00:00Z", body["run_at"]!!.jsonPrimitive.content)
        assertEquals(10, body["samples"]!!.jsonArray.size)
        assertEquals("3.0", body["samples"]!!.jsonArray[0].jsonObject["accuracy_m"]!!.jsonPrimitive.content)
        assertFalse("optional known_point left out, not null", body.containsKey("known_point"))
    }

    @Test
    fun `field logs go to field-logs and leave out the other kind`() = runTest {
        server.enqueue(MockResponse().setResponseCode(201))
        val log = FieldLogRequest(
            clientEventId = "0193f0a0-0000-7000-8000-000000000002",
            kind = FieldLogRequest.KIND_NFC_READ,
            recordedAt = isoUtc(1_800_000_000_000),
            nfcReads = listOf(NfcRead(isoUtc(1_800_000_000_500), "NTAG215", readMs = null, success = false)),
        )
        assertEquals(UploadOutcome.Accepted, api().upload(log))
        val request = server.takeRequest()
        assertEquals("/api/v1/device/field-logs", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("nfc_read", body["kind"]!!.jsonPrimitive.content)
        assertFalse(body.containsKey("connectivity"))
        val read = body["nfc_reads"]!!.jsonArray[0].jsonObject
        assertFalse("missed tap has no read_ms", read.containsKey("read_ms"))
        assertEquals("false", read["success"]!!.jsonPrimitive.content)
    }

    @Test
    fun `validation error maps to rejected with the first field message`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(422).setHeader("Content-Type", "application/json").setBody(
                """{"message":"The samples field must have at least 10 items.",
                   "errors":{"samples":["The samples field must have at least 10 items."]}}""",
            ),
        )
        assertEquals(
            UploadOutcome.Rejected(422, null, "samples: The samples field must have at least 10 items."),
            api().upload(gps),
        )
    }

    @Test
    fun `duplicate means already stored`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"duplicate","result":{}}"""))
        server.enqueue(MockResponse().setResponseCode(409))
        assertEquals(UploadOutcome.Accepted, api().upload(gps))
        assertEquals(UploadOutcome.Accepted, api().upload(gps))
    }

    @Test
    fun `revoked tablet is unauthorized with its code`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Unauthenticated.","code":"device_revoked"}"""))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Unauthenticated."}"""))
        val revoked = api().upload(gps) as UploadOutcome.Unauthorized
        assertTrue(revoked.revoked)
        val unknown = api().upload(gps) as UploadOutcome.Unauthorized
        assertFalse(unknown.revoked)
    }

    @Test
    fun `missing endpoint and server errors keep the record pending`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(UploadOutcome.EndpointMissing, api().upload(gps))
        assertTrue(api().upload(gps) is UploadOutcome.TryLater)
    }

    @Test
    fun `enrol sends the code without a token and returns the device token`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"token":"tok-123","device_id":"dev-1","tenant_id":"ten-1"}"""),
        )
        val outcome = FieldTestApi.enrol(server.url("/").toString(), EnrolRequest("K7Q2M9XD", "Field test tablet", "SM-X200", "0.1.0"), "0.1.0")
        assertEquals(EnrolOutcome.Enrolled(EnrolResponse("tok-123", "dev-1", "ten-1")), outcome)
        val request = server.takeRequest()
        assertEquals("/api/v1/device/enrol", request.path)
        assertNull(request.getHeader("Authorization"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("K7Q2M9XD", body["code"]!!.jsonPrimitive.content)
        assertEquals("0.1.0", body["app_version"]!!.jsonPrimitive.content)
    }

    @Test
    fun `enrol with a bad code, too many tries or an old app`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(422).setBody(
                """{"message":"This code is wrong, used or expired.","errors":{"code":["This code is wrong, used or expired."]}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(422).setBody(
                """{"message":"The label is too long.","errors":{"label":["The label is too long."]}}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(426).setBody("""{"message":"Please update the app.","code":"app_update_required"}"""))
        server.enqueue(MockResponse().setResponseCode(404))
        val url = server.url("/").toString()
        val request = EnrolRequest("BADCODE1", "", "SM-X200", "0.1.0")
        assertEquals(EnrolOutcome.InvalidCode(), FieldTestApi.enrol(url, request, "0.1.0"))
        assertEquals(EnrolOutcome.InvalidCode("label: The label is too long."), FieldTestApi.enrol(url, request, "0.1.0"))
        assertEquals(EnrolOutcome.TooManyTries, FieldTestApi.enrol(url, request, "0.1.0"))
        assertEquals(EnrolOutcome.UpdateRequired, FieldTestApi.enrol(url, request, "0.1.0"))
        assertEquals(EnrolOutcome.Failed("HTTP 404"), FieldTestApi.enrol(url, request, "0.1.0"))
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
