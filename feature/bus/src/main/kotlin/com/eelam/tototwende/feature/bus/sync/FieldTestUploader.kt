package com.eelam.tototwende.feature.bus.sync

import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.database.SyncStatus
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.FieldTestApi
import com.eelam.tototwende.core.network.UploadOutcome
import javax.inject.Inject

/** What the worker should do after a run. */
internal enum class RunResult { DONE, RETRY, STOP }

/**
 * Uploads every pending field-test record, oldest first, one request each. Each record
 * is idempotent on client_event_id, so a retry after a lost response is safe.
 */
internal class FieldTestUploader @Inject constructor(
    private val settings: UploadSettings,
    private val mapper: FieldTestPayloadMapper,
    private val gpsDao: GpsTestDao,
    private val nfcDao: NfcTestDao,
    private val routeDao: RouteRecordingDao,
    private val appInfo: AppInfo,
) {
    suspend fun run(): RunResult {
        val target = settings.target.value
        if (target == null) {
            report(0, 0, UploadProblem.NOT_CONFIGURED, null)
            return RunResult.DONE // nothing to do until settings are entered
        }
        val api = FieldTestApi(target, appInfo.versionName)

        var uploaded = 0
        var rejected = 0
        var endpointMissing: String? = null

        // Returns false when the whole run must stop.
        suspend fun handle(id: String, outcome: UploadOutcome, setStatus: suspend (String, String, String?) -> Unit): Boolean =
            when (outcome) {
                UploadOutcome.Accepted -> {
                    setStatus(id, SyncStatus.SYNCED, null); uploaded++; true
                }
                is UploadOutcome.Rejected -> {
                    val why = listOfNotNull("HTTP ${outcome.status}", outcome.code, outcome.detail).joinToString(" · ")
                    setStatus(id, SyncStatus.REJECTED, why); rejected++; true
                }
                UploadOutcome.EndpointMissing -> {
                    endpointMissing = "HTTP 404"; true // other kinds may still work
                }
                is UploadOutcome.Unauthorized -> {
                    if (outcome.revoked) {
                        // The school removed this tablet: drop the token, it must enrol again.
                        settings.forgetToken()
                        report(uploaded, rejected, UploadProblem.REVOKED, outcome.code)
                    } else {
                        report(uploaded, rejected, UploadProblem.UNAUTHORIZED, "HTTP ${outcome.status}")
                    }
                    false
                }
                is UploadOutcome.TryLater -> {
                    report(uploaded, rejected, UploadProblem.UNREACHABLE, outcome.reason); false
                }
            }

        for (rec in routeDao.pendingRecordings()) {
            if (!handle(rec.clientEventId, uploadRoute(api, mapper.route(rec)), routeDao::setSyncStatus)) return stopOrRetry()
        }
        for (test in gpsDao.pendingTests()) {
            if (!handle(test.clientEventId, api.upload(mapper.gps(test)), gpsDao::setSyncStatus)) return stopOrRetry()
        }
        for (session in nfcDao.pendingSessions()) {
            if (!handle(session.clientEventId, api.upload(mapper.nfc(session)), nfcDao::setSyncStatus)) return stopOrRetry()
        }

        report(uploaded, rejected, endpointMissing?.let { UploadProblem.ENDPOINT_MISSING }, endpointMissing)
        return RunResult.DONE
    }

    /**
     * The route, then its connectivity logs. Synced only when all are stored; each is
     * idempotent, so a retry resends the route harmlessly (the server answers duplicate).
     */
    private suspend fun uploadRoute(api: FieldTestApi, route: RouteUpload): UploadOutcome {
        val outcome = api.upload(route.recording)
        if (outcome != UploadOutcome.Accepted) return outcome
        for (log in route.connectivityLogs) {
            when (val logOutcome = api.upload(log)) {
                UploadOutcome.Accepted -> Unit
                is UploadOutcome.Rejected -> return logOutcome.copy(detail = "connectivity log: ${logOutcome.detail.orEmpty()}")
                else -> return logOutcome
            }
        }
        return UploadOutcome.Accepted
    }

    /** Unauthorized or revoked needs a person to fix settings; anything else is worth retrying. */
    private fun stopOrRetry(): RunResult = when (settings.lastReport.value?.problem) {
        UploadProblem.UNAUTHORIZED, UploadProblem.REVOKED -> RunResult.STOP
        else -> RunResult.RETRY
    }

    private fun report(uploaded: Int, rejected: Int, problem: UploadProblem?, detail: String?) {
        settings.record(UploadReport(System.currentTimeMillis(), uploaded, rejected, problem, detail))
    }
}
