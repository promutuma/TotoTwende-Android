package com.eelam.tototwende.feature.bus.sync

import android.content.Context
import androidx.core.content.edit
import com.eelam.tototwende.core.auth.SecureStores
import com.eelam.tototwende.core.network.EnrolResponse
import com.eelam.tototwende.core.network.UploadTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Why the last upload run stopped short. */
enum class UploadProblem { NOT_CONFIGURED, UNAUTHORIZED, REVOKED, ENDPOINT_MISSING, UNREACHABLE }

data class UploadReport(
    val atEpochMillis: Long,
    val uploaded: Int,
    val rejected: Int,
    val problem: UploadProblem?,
    /** Raw detail for the coordinator to pass on (HTTP status, exception name). */
    val detail: String?,
)

/** What this tablet got from POST /device/enrol. */
data class Enrolment(val baseUrl: String, val deviceId: String, val tenantId: String, val atEpochMillis: Long)

/**
 * This tablet's enrolment: server address, device and school ids (plain app-private
 * preferences, backup off) and the device token (Keystore-backed [SecureStores.bus],
 * notes 07 §2.1), plus the last field-test upload report.
 */
@Singleton
class UploadSettings @Inject constructor(@ApplicationContext context: Context, private val stores: SecureStores) {
    private val prefs = context.getSharedPreferences("field_test_upload", Context.MODE_PRIVATE)

    init {
        // Builds before 6 Dec 2026 kept the token in plain preferences: move it.
        prefs.getString(KEY_TOKEN, null)?.let { old ->
            stores.bus.putString(KEY_TOKEN, old)
            prefs.edit { remove(KEY_TOKEN) }
        }
    }

    private val _target = MutableStateFlow(readTarget())
    val target: StateFlow<UploadTarget?> = _target.asStateFlow()

    private val _enrolment = MutableStateFlow(readEnrolment())
    val enrolment: StateFlow<Enrolment?> = _enrolment.asStateFlow()

    private val _lastReport = MutableStateFlow(readReport())
    val lastReport: StateFlow<UploadReport?> = _lastReport.asStateFlow()

    private val _officePhone = MutableStateFlow(prefs.getString(KEY_OFFICE_PHONE, null))

    /**
     * The school office number shown with Emergency. Set by a coordinator in the field tools:
     * the contract gives the tablet no office number yet (proposed as `settings.office_phone`).
     * Not a driver or handler number (N10). A wipe removes it.
     */
    val officePhone: StateFlow<String?> = _officePhone.asStateFlow()

    fun setOfficePhone(phone: String?) {
        val value = phone?.trim()?.ifBlank { null }
        prefs.edit { if (value == null) remove(KEY_OFFICE_PHONE) else putString(KEY_OFFICE_PHONE, value) }
        _officePhone.value = value
    }

    /** The server address typed last, kept even when the tablet is not enrolled. */
    val lastBaseUrl: String get() = prefs.getString(KEY_URL, null).orEmpty()

    fun saveEnrolment(baseUrl: String, response: EnrolResponse) {
        stores.bus.putString(KEY_TOKEN, response.token)
        prefs.edit {
            putString(KEY_URL, baseUrl.trim())
            putString(KEY_DEVICE_ID, response.deviceId)
            putString(KEY_TENANT_ID, response.tenantId)
            putLong(KEY_ENROLLED_AT, System.currentTimeMillis())
        }
        refresh()
    }

    /** After a device_revoked answer: the token is dead; keep the address for re-enrolling. */
    fun forgetToken() {
        stores.bus.remove(KEY_TOKEN)
        prefs.edit {
            remove(KEY_DEVICE_ID)
            remove(KEY_TENANT_ID)
            remove(KEY_ENROLLED_AT)
        }
        refresh()
    }

    fun record(report: UploadReport) {
        prefs.edit {
            putLong(KEY_AT, report.atEpochMillis)
            putInt(KEY_UPLOADED, report.uploaded)
            putInt(KEY_REJECTED, report.rejected)
            putString(KEY_PROBLEM, report.problem?.name)
            putString(KEY_DETAIL, report.detail)
        }
        _lastReport.value = report
    }

    /** Wipe (notes 07 §2.8): everything but the server address typed last. */
    fun clearAll() {
        val url = lastBaseUrl
        prefs.edit {
            clear()
            if (url.isNotBlank()) putString(KEY_URL, url)
        }
        refresh()
        _lastReport.value = null
        _officePhone.value = null
    }

    private fun refresh() {
        _target.value = readTarget()
        _enrolment.value = readEnrolment()
    }

    /** Only an enrolled token counts: a token typed in by an older build has no device ID. */
    private fun readTarget(): UploadTarget? {
        val url = prefs.getString(KEY_URL, null).orEmpty()
        val token = stores.bus.getString(KEY_TOKEN).orEmpty()
        val enrolled = !prefs.getString(KEY_DEVICE_ID, null).isNullOrBlank()
        return if (url.isBlank() || token.isBlank() || !enrolled) null else UploadTarget(url, token)
    }

    private fun readEnrolment(): Enrolment? {
        val url = prefs.getString(KEY_URL, null) ?: return null
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: return null
        val tenantId = prefs.getString(KEY_TENANT_ID, null) ?: return null
        if (stores.bus.getString(KEY_TOKEN).isNullOrBlank()) return null
        return Enrolment(url, deviceId, tenantId, prefs.getLong(KEY_ENROLLED_AT, 0))
    }

    private fun readReport(): UploadReport? {
        if (!prefs.contains(KEY_AT)) return null
        return UploadReport(
            atEpochMillis = prefs.getLong(KEY_AT, 0),
            uploaded = prefs.getInt(KEY_UPLOADED, 0),
            rejected = prefs.getInt(KEY_REJECTED, 0),
            problem = prefs.getString(KEY_PROBLEM, null)?.let { runCatching { UploadProblem.valueOf(it) }.getOrNull() },
            detail = prefs.getString(KEY_DETAIL, null),
        )
    }

    companion object {
        /** 9 to 15 digits, optionally with +, spaces, dashes or brackets: 0712 345 678, +254 20 123 4567. */
        fun isValidPhone(phone: String): Boolean {
            val t = phone.trim()
            return t.matches(PHONE) && t.count(Char::isDigit) in 9..15
        }

        private val PHONE = Regex("""^\+?[0-9 ()-]+$""")
        private const val KEY_URL = "base_url"
        private const val KEY_OFFICE_PHONE = "office_phone"
        private const val KEY_TOKEN = "token"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_TENANT_ID = "tenant_id"
        private const val KEY_ENROLLED_AT = "enrolled_at"
        private const val KEY_AT = "last_at"
        private const val KEY_UPLOADED = "last_uploaded"
        private const val KEY_REJECTED = "last_rejected"
        private const val KEY_PROBLEM = "last_problem"
        private const val KEY_DETAIL = "last_detail"
    }
}
