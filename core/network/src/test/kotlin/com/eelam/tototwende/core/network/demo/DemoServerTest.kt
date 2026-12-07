package com.eelam.tototwende.core.network.demo

import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.BusApi
import com.eelam.tototwende.core.network.CardIssueClaimRequest
import com.eelam.tototwende.core.network.CardReadRequest
import com.eelam.tototwende.core.network.TripEventRequest
import com.eelam.tototwende.core.network.ConsentRequest
import com.eelam.tototwende.core.network.EnrolOutcome
import com.eelam.tototwende.core.network.EnrolRequest
import com.eelam.tototwende.core.network.FieldTestApi
import com.eelam.tototwende.core.network.OtpVerifyRequest
import com.eelam.tototwende.core.network.ParentApi
import com.eelam.tototwende.core.network.StartTripRequest
import com.eelam.tototwende.core.network.UploadTarget
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

/** The in-app demo answers the real clients, with the contract's shapes, and never needs a network. */
class DemoServerTest {
    @Before
    fun setUp() {
        DemoServer.storageDir = null
        DemoServer.latencyMs = 0
        DemoServer.reset()
    }

    @After
    fun tearDown() {
        DemoServer.reset()
    }

    @Test
    fun parentSignsInConsentsAndSeesHistory() = runTest {
        var token: String? = null
        val api = ParentApi(DEMO_BASE_URL, "test", accessToken = { token })
        assertTrue(api.requestOtp("+254712345678") is ApiResult.Ok)
        val wrong = api.verifyOtp(OtpVerifyRequest("+254712345678", "000000", "test"))
        assertEquals("otp_invalid", (wrong as ApiResult.Failed).code)
        val tokens = api.verifyOtp(OtpVerifyRequest("+254712345678", DemoServer.OTP, "test")) as ApiResult.Ok
        token = tokens.body.accessToken

        val children = (api.children() as ApiResult.Ok).body.data
        assertEquals(listOf("Amani", "Baraka"), children.map { it.firstName })
        assertTrue(children.all { it.consentStatus == "pending" })
        // Seeded morning: Amani tapped off at school.
        assertEquals("alighted", children.first().today.am)

        val notice = (api.privacyNotice("en") as ApiResult.Ok).body
        val consent = api.consent("s1", ConsentRequest(accept = true, noticeVersion = notice.version)) as ApiResult.Ok
        assertEquals("active", consent.body.consentStatus)

        val history = (api.history("s1", days = 30) as ApiResult.Ok).body
        assertTrue("today plus four school days, both trips", history.data.size >= 9)
        // Amani has one late (delayed) tap; Baraka has a manual tap and a missed afternoon.
        assertTrue(history.data.any { day -> day.taps.any { it.delayed } })
        val baraka = (api.history("s2", days = 30) as ApiResult.Ok).body.data
        assertTrue(baraka.any { day -> day.taps.any { it.source == "manual" } })
        assertTrue(baraka.any { it.state == "no_tap_recorded" })
    }

    @Test
    fun tabletEnrolsStartsTripAndTaps() = runTest {
        val enrolled = FieldTestApi.enrol(DEMO_BASE_URL, EnrolRequest(code = DemoServer.ENROLMENT_CODE, model = "test", appVersion = "test"), "test")
        val token = (enrolled as EnrolOutcome.Enrolled).response.token
        val api = BusApi(UploadTarget(DEMO_BASE_URL, token), "test")

        val config = (api.config() as ApiResult.Ok).body
        assertEquals(2, config.handlers.size)
        val roster = (api.roster("r1", null) as ApiResult.Ok).body
        assertEquals(8, roster.students.size)
        // No consent yet for the demo parent's two children, no card for Zawadi.
        assertEquals(setOf("s3", "s5", "s6", "s7", "s8"), roster.students.filter { it.trackable }.map { it.id }.toSet())

        val tripId = UUID.randomUUID().toString()
        fun start(pin: String) = StartTripRequest(
            clientEventId = tripId, routeId = "r1", direction = "am", handlerId = "h1", pin = pin,
            deviceTime = Instant.now().toString(), rosterVersion = roster.version,
        )
        assertEquals("pin_invalid", (api.startTrip(start("000000")) as ApiResult.Failed).code)
        assertEquals(tripId, (api.startTrip(start(DemoServer.PIN)) as ApiResult.Ok).body.tripId)

        // A delay report on the running trip, and its replay.
        val event = TripEventRequest(clientEventId = UUID.randomUUID().toString(), kind = TripEventRequest.DELAY, deviceTime = Instant.now().toString())
        val first = api.tripEvent(tripId, event) as ApiResult.Ok
        assertEquals(201, first.status)
        assertEquals("duplicate", (api.tripEvent(tripId, event) as ApiResult.Ok).body.status)
    }

    @Test
    fun coordinatorClaimsCardIssueAndSendsCards() = runTest {
        val enrolled = FieldTestApi.enrol(DEMO_BASE_URL, EnrolRequest(code = DemoServer.ENROLMENT_CODE, model = "test", appVersion = "test"), "test")
        val api = BusApi(UploadTarget(DEMO_BASE_URL, (enrolled as EnrolOutcome.Enrolled).response.token), "test")
        val session = (api.cardIssueSessions() as ApiResult.Ok).body.data.single()
        assertEquals(DemoServer.ISSUE_CODE, session.code)

        val read = CardReadRequest(session.id, "04a1b2c3d4e5f6")
        assertEquals(403, (api.cardRead(read) as ApiResult.Failed).status)
        assertEquals("pin_invalid", (api.claimCardIssueSession(session.id, CardIssueClaimRequest("h1", "000000")) as ApiResult.Failed).code)
        assertEquals("claimed", (api.claimCardIssueSession(session.id, CardIssueClaimRequest("h1", DemoServer.PIN)) as ApiResult.Ok).body.status)
        assertEquals(202, (api.cardRead(read) as ApiResult.Ok).status)
        val closed = api.cardRead(CardReadRequest(UUID.randomUUID().toString(), "04a1b2c3d4e5f6")) as ApiResult.Failed
        assertEquals("issue_session_closed", closed.code)
    }
}
