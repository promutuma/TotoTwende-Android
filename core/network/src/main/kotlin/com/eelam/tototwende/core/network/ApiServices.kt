package com.eelam.tototwende.core.network

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/*
 * API paths (contracts/openapi/api-v1.yaml, server prefix /api/v1). ContractDriftTest
 * checks every method here against the pinned contract: path, verb, x-status,
 * request and response schemas.
 */

/** Bus mode and the field-test kit: device token (except enrol). */
internal interface DeviceService {
    @POST("api/v1/device/enrol")
    suspend fun enrol(@Body body: EnrolRequest): Response<EnrolResponse>

    @GET("api/v1/device/config")
    suspend fun config(): Response<DeviceConfig>

    @GET("api/v1/device/roster")
    suspend fun roster(@Query("route_id") routeId: String, @Query("since_version") sinceVersion: Int?): Response<Roster>

    @POST("api/v1/device/trips")
    suspend fun startTrip(@Body body: StartTripRequest): Response<StartTripResponse>

    @POST("api/v1/device/trips/{trip_id}/end")
    suspend fun endTrip(@Path("trip_id") tripId: String, @Body body: EndTripRequest): Response<EndTripResponse>

    @POST("api/v1/device/taps")
    suspend fun taps(@Body body: TapBatch): Response<TapBatchResult>

    @POST("api/v1/device/pings")
    suspend fun pings(@Body body: PingBatch): Response<Unit>

    @POST("api/v1/device/heartbeat")
    suspend fun heartbeat(@Body body: Heartbeat): Response<Unit>

    @POST("api/v1/device/trips/{trip_id}/events")
    suspend fun tripEvent(@Path("trip_id") tripId: String, @Body body: TripEventRequest): Response<IngestAck>

    @GET("api/v1/device/card-issue-sessions")
    suspend fun cardIssueSessions(): Response<CardIssueSessionList>

    @POST("api/v1/device/card-issue-sessions/{session_id}/claims")
    suspend fun claimCardIssueSession(
        @Path("session_id") sessionId: String,
        @Body body: CardIssueClaimRequest,
    ): Response<CardIssueClaim>

    @POST("api/v1/device/card-reads")
    suspend fun cardRead(@Body body: CardReadRequest): Response<Unit>

    @POST("api/v1/device/gps-tests")
    suspend fun gpsTest(@Body body: GpsTestRequest): Response<ResponseBody>

    @POST("api/v1/device/route-recordings")
    suspend fun routeRecording(@Body body: RouteRecordingRequest): Response<ResponseBody>

    @POST("api/v1/device/field-logs")
    suspend fun fieldLog(@Body body: FieldLogRequest): Response<ResponseBody>
}

/** Parent mode: parent access token (except the OTP and refresh calls). */
internal interface ParentService {
    @POST("api/v1/parent/otp/request")
    suspend fun otpRequest(@Body body: OtpRequest): Response<OtpRequested>

    @POST("api/v1/parent/otp/verify")
    suspend fun otpVerify(@Body body: OtpVerifyRequest): Response<ParentTokens>

    @POST("api/v1/parent/token/refresh")
    suspend fun refresh(@Body body: RefreshRequest): Response<ParentTokens>

    @POST("api/v1/parent/logout")
    suspend fun logout(): Response<Unit>

    @POST("api/v1/parent/logout-all")
    suspend fun logoutAll(): Response<Unit>

    @GET("api/v1/parent/me")
    suspend fun me(): Response<Guardian>

    @GET("api/v1/parent/children")
    suspend fun children(): Response<ChildList>

    @GET("api/v1/parent/children/{student_id}/history")
    suspend fun history(
        @Path("student_id") studentId: String,
        @Query("days") days: Int?,
        @Query("cursor") cursor: String?,
        @Query("limit") limit: Int?,
    ): Response<ChildHistory>

    @GET("api/v1/parent/children/{student_id}/live")
    suspend fun live(@Path("student_id") studentId: String): Response<ChildLive>

    @GET("api/v1/parent/privacy-notice")
    suspend fun privacyNotice(@Query("lang") lang: String?, @Query("student_id") studentId: String?): Response<PrivacyNotice>

    @POST("api/v1/parent/children/{student_id}/consent")
    suspend fun consent(@Path("student_id") studentId: String, @Body body: ConsentRequest): Response<ConsentState>

    @GET("api/v1/parent/notification-prefs")
    suspend fun notificationPrefs(): Response<NotificationPrefs>

    @PUT("api/v1/parent/notification-prefs")
    suspend fun updateNotificationPrefs(@Body body: NotificationPrefs): Response<NotificationPrefs>
}
