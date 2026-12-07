package com.eelam.tototwende.core.network

import okhttp3.OkHttpClient

/**
 * Parent-mode client. [accessToken] is read on every call, so the session can swap in a
 * refreshed token without building a new client. Refresh and retry live in the parent
 * module's session, which knows where the refresh token is kept.
 */
class ParentApi(
    baseUrl: String,
    appVersion: String,
    accessToken: () -> String?,
    client: OkHttpClient = ApiClient.defaultClient(),
) {
    private val service: ParentService = ApiClient.create(baseUrl, ApiMode.PARENT, appVersion, client, accessToken)

    suspend fun requestOtp(phone: String): ApiResult<OtpRequested> = ApiClient.call { service.otpRequest(OtpRequest(phone)) }

    suspend fun verifyOtp(body: OtpVerifyRequest): ApiResult<ParentTokens> = ApiClient.call { service.otpVerify(body) }

    suspend fun refresh(refreshToken: String): ApiResult<ParentTokens> =
        ApiClient.call { service.refresh(RefreshRequest(refreshToken)) }

    suspend fun logout(): ApiResult<Unit> = ApiClient.call { service.logout() }

    suspend fun logoutAll(): ApiResult<Unit> = ApiClient.call { service.logoutAll() }

    suspend fun me(): ApiResult<Guardian> = ApiClient.call { service.me() }

    suspend fun children(): ApiResult<ChildList> = ApiClient.call { service.children() }

    suspend fun history(studentId: String, days: Int? = null, cursor: String? = null, limit: Int? = null): ApiResult<ChildHistory> =
        ApiClient.call { service.history(studentId, days, cursor, limit) }

    suspend fun live(studentId: String): ApiResult<ChildLive> = ApiClient.call { service.live(studentId) }

    suspend fun privacyNotice(lang: String, studentId: String? = null): ApiResult<PrivacyNotice> =
        ApiClient.call { service.privacyNotice(lang, studentId) }

    suspend fun consent(studentId: String, body: ConsentRequest): ApiResult<ConsentState> =
        ApiClient.call { service.consent(studentId, body) }

    suspend fun notificationPrefs(): ApiResult<NotificationPrefs> = ApiClient.call { service.notificationPrefs() }

    suspend fun updateNotificationPrefs(body: NotificationPrefs): ApiResult<NotificationPrefs> =
        ApiClient.call { service.updateNotificationPrefs(body) }
}
