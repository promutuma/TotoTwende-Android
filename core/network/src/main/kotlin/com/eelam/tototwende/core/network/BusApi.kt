package com.eelam.tototwende.core.network

import okhttp3.OkHttpClient

/**
 * Bus-mode client for one enrolled tablet. Cheap to build; the bus module builds one per
 * sync run from the stored server address and device token.
 */
class BusApi(target: UploadTarget, appVersion: String, client: OkHttpClient = ApiClient.defaultClient()) {
    private val service: DeviceService =
        ApiClient.create(target.baseUrl, ApiMode.BUS, appVersion, client) { target.token }

    suspend fun config(): ApiResult<DeviceConfig> = ApiClient.call { service.config() }

    suspend fun roster(routeId: String, sinceVersion: Int?): ApiResult<Roster> =
        ApiClient.call { service.roster(routeId, sinceVersion) }

    suspend fun startTrip(body: StartTripRequest): ApiResult<StartTripResponse> = ApiClient.call { service.startTrip(body) }

    suspend fun endTrip(tripId: String, body: EndTripRequest): ApiResult<EndTripResponse> =
        ApiClient.call { service.endTrip(tripId, body) }

    suspend fun taps(body: TapBatch): ApiResult<TapBatchResult> = ApiClient.call { service.taps(body) }

    suspend fun pings(body: PingBatch): ApiResult<Unit> = ApiClient.call { service.pings(body) }

    suspend fun heartbeat(body: Heartbeat): ApiResult<Unit> = ApiClient.call { service.heartbeat(body) }

    suspend fun tripEvent(tripId: String, body: TripEventRequest): ApiResult<IngestAck> =
        ApiClient.call { service.tripEvent(tripId, body) }

    suspend fun cardIssueSessions(): ApiResult<CardIssueSessionList> = ApiClient.call { service.cardIssueSessions() }

    suspend fun claimCardIssueSession(sessionId: String, body: CardIssueClaimRequest): ApiResult<CardIssueClaim> =
        ApiClient.call { service.claimCardIssueSession(sessionId, body) }

    suspend fun cardRead(body: CardReadRequest): ApiResult<Unit> = ApiClient.call { service.cardRead(body) }

    companion object {
        /** The trip already active on this bus, from a 409 `trip_already_active` body. */
        fun conflictTripId(failed: ApiResult.Failed): String? = failed.rawBody?.let { raw ->
            runCatching { ApiClient.json.decodeFromString<TripConflictError>(raw).tripId }.getOrNull()
        }

        /** 401 `device_revoked`: the school removed this tablet; wipe it (notes 07 §2.8). */
        fun isRevoked(result: ApiResult<*>): Boolean =
            result is ApiResult.Failed && result.status == 401 && result.code == ErrorCodes.DEVICE_REVOKED
    }
}
