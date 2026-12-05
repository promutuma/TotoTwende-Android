package com.eelam.tototwende.feature.bus.nfctest

import com.eelam.tototwende.core.database.NfcTestAttemptEntity
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.NfcTestSessionEntity
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.model.NfcAttempt
import com.eelam.tototwende.core.model.NfcReadSummary
import com.eelam.tototwende.core.model.NfcTestConfig
import com.eelam.tototwende.core.model.Uuid7
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import javax.inject.Inject
import javax.inject.Singleton

data class NfcTestRun(
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long,
    val cardLabel: String,
    val testerName: String,
    val conditions: String,
    val config: NfcTestConfig,
    val attempts: List<NfcAttempt>,
    val summary: NfcReadSummary,
)

@Singleton
class NfcTestRepository @Inject constructor(
    private val dao: NfcTestDao,
    private val uploads: UploadScheduler,
    private val appInfo: AppInfo,
) {
    val sessions = dao.observeSessions()

    /** Saves the session and every attempt as one pending event. Returns its client_event_id. */
    suspend fun save(run: NfcTestRun): String {
        val id = Uuid7.generateString(run.startedAtEpochMillis)
        val s = run.summary
        val session = NfcTestSessionEntity(
            clientEventId = id,
            startedAtEpochMillis = run.startedAtEpochMillis,
            endedAtEpochMillis = run.endedAtEpochMillis,
            cardLabel = run.cardLabel,
            testerName = run.testerName,
            conditions = run.conditions,
            targetTaps = run.config.targetTaps,
            attempts = s.attempts,
            successfulReads = s.successfulReads,
            failedReads = s.failedReads,
            missed = s.missed,
            successRate = s.successRate,
            uniqueCards = s.uniqueCards,
            readP50Millis = s.readP50Millis,
            readP95Millis = s.readP95Millis,
            readMaxMillis = s.readMaxMillis,
            rapidRepeats = s.rapidRepeats,
            randomUidCards = s.randomUidCards,
            result = s.result.name.lowercase(),
            failReasons = s.failReasons.joinToString(",") { it.name },
            deviceModel = appInfo.deviceModel,
            osVersion = appInfo.osVersion,
            appVersion = appInfo.versionName,
        )
        val attempts = run.attempts.mapIndexed { index, attempt ->
            when (attempt) {
                is NfcAttempt.Missed -> NfcTestAttemptEntity(
                    sessionId = id,
                    seq = index,
                    atEpochMillis = attempt.atEpochMillis,
                    outcome = "missed",
                    uidHex = null,
                    techs = null,
                    sak = null,
                    atqaHex = null,
                    readMillis = null,
                    error = null,
                )
                is NfcAttempt.Read -> NfcTestAttemptEntity(
                    sessionId = id,
                    seq = index,
                    atEpochMillis = attempt.atEpochMillis,
                    outcome = if (attempt.read.success) "read_ok" else "read_failed",
                    uidHex = attempt.read.uidHex,
                    techs = attempt.read.techs.joinToString(","),
                    sak = attempt.read.sak,
                    atqaHex = attempt.read.atqaHex,
                    readMillis = attempt.read.readMillis,
                    error = attempt.read.error,
                )
            }
        }
        dao.insertWithAttempts(session, attempts)
        uploads.requestUpload()
        return id
    }
}
