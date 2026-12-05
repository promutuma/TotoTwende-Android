package com.eelam.tototwende.feature.bus.sync

import android.content.Context
import androidx.core.content.edit
import com.eelam.tototwende.core.network.UploadTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Why the last upload run stopped short. */
enum class UploadProblem { NOT_CONFIGURED, UNAUTHORIZED, ENDPOINT_MISSING, UNREACHABLE }

data class UploadReport(
    val atEpochMillis: Long,
    val uploaded: Int,
    val rejected: Int,
    val problem: UploadProblem?,
    /** Raw detail for the coordinator to pass on (HTTP status, exception name). */
    val detail: String?,
)

/**
 * Server address and field-test upload token, typed in on the tablet, plus the last
 * run's report. Field-test build only: plain app-private preferences (backup is off).
 * Real bus mode keeps its device refresh secret in core/auth (Keystore-backed), and
 * gets the server address from the build, not from a text field.
 */
@Singleton
class UploadSettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("field_test_upload", Context.MODE_PRIVATE)

    private val _target = MutableStateFlow(readTarget())
    val target: StateFlow<UploadTarget?> = _target.asStateFlow()

    private val _lastReport = MutableStateFlow(readReport())
    val lastReport: StateFlow<UploadReport?> = _lastReport.asStateFlow()

    fun save(baseUrl: String, token: String) {
        prefs.edit {
            putString(KEY_URL, baseUrl.trim())
            putString(KEY_TOKEN, token.trim())
        }
        _target.value = readTarget()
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

    private fun readTarget(): UploadTarget? {
        val url = prefs.getString(KEY_URL, null).orEmpty()
        val token = prefs.getString(KEY_TOKEN, null).orEmpty()
        return if (url.isBlank() || token.isBlank()) null else UploadTarget(url, token)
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

    private companion object {
        const val KEY_URL = "base_url"
        const val KEY_TOKEN = "token"
        const val KEY_AT = "last_at"
        const val KEY_UPLOADED = "last_uploaded"
        const val KEY_REJECTED = "last_rejected"
        const val KEY_PROBLEM = "last_problem"
        const val KEY_DETAIL = "last_detail"
    }
}
