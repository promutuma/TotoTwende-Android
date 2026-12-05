package com.eelam.tototwende.feature.bus.gpstest

import com.eelam.tototwende.core.database.GpsAccuracyTestEntity
import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.GpsTestSampleEntity
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.model.GeoPoint
import com.eelam.tototwende.core.model.GpsAccuracySummary
import com.eelam.tototwende.core.model.GpsTestConfig
import com.eelam.tototwende.core.model.LocationFix
import com.eelam.tototwende.core.model.Uuid7
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import javax.inject.Inject
import javax.inject.Singleton

data class GpsTestRun(
    val runAtEpochMillis: Long,
    val locationLabel: String,
    val testerName: String,
    val reference: GeoPoint?,
    val config: GpsTestConfig,
    val fixes: List<LocationFix>,
    val summary: GpsAccuracySummary,
)

@Singleton
class GpsTestRepository @Inject constructor(
    private val dao: GpsTestDao,
    private val uploads: UploadScheduler,
    private val appInfo: AppInfo,
) {
    val tests = dao.observeTests()

    /** Saves the test and its raw fixes as one pending event. Returns its client_event_id. */
    suspend fun save(run: GpsTestRun): String {
        val id = Uuid7.generateString(run.runAtEpochMillis)
        val s = run.summary
        val test = GpsAccuracyTestEntity(
            clientEventId = id,
            runAtEpochMillis = run.runAtEpochMillis,
            locationLabel = run.locationLabel,
            testerName = run.testerName,
            durationSeconds = run.config.durationSeconds,
            thresholdM = run.config.thresholdMeters,
            samples = s.samples,
            accuracyP50M = s.accuracyP50M,
            accuracyP95M = s.accuracyP95M,
            accuracyMaxM = s.accuracyMaxM,
            referenceLat = run.reference?.lat,
            referenceLng = run.reference?.lng,
            cep50M = s.cep50M,
            cep95M = s.cep95M,
            offsetMaxM = s.offsetMaxM,
            result = s.result.name.lowercase(),
            failReasons = s.failReasons.joinToString(",") { it.name },
            deviceModel = appInfo.deviceModel,
            osVersion = appInfo.osVersion,
            appVersion = appInfo.versionName,
        )
        val samples = run.fixes.mapIndexed { index, fix ->
            GpsTestSampleEntity(
                testId = id,
                seq = index,
                timeEpochMillis = fix.timeEpochMillis,
                lat = fix.lat,
                lng = fix.lng,
                accuracyM = fix.accuracyM,
                speedMps = fix.speedMps,
                provider = fix.provider,
            )
        }
        dao.insertWithSamples(test, samples)
        uploads.requestUpload()
        return id
    }
}
