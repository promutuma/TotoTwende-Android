package com.eelam.tototwende.feature.bus.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.eelam.tototwende.core.database.GpsTestDao
import com.eelam.tototwende.core.database.NfcTestDao
import com.eelam.tototwende.core.database.RouteRecordingDao
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.isoUtc
import com.eelam.tototwende.feature.bus.route.batteryDrain
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject

/**
 * The JSON file in the export: everything measured, richer than the upload bodies.
 * v2: records are no longer the upload bodies; route points carry cell generation and dBm.
 */
@Serializable
internal data class FieldTestExport(
    @SerialName("export_version") val exportVersion: Int = 2,
    @SerialName("exported_at") val exportedAt: String,
    val device: DeviceInfo,
    @SerialName("gps_tests") val gpsTests: List<GpsTestRecord>,
    @SerialName("route_recordings") val routeRecordings: List<RouteRecordingRecord>,
    @SerialName("nfc_tests") val nfcTests: List<NfcTestRecord>,
)

data class ExportSummary(val gpsTests: Int, val routeRecordings: Int, val nfcSessions: Int) {
    val isEmpty: Boolean get() = gpsTests + routeRecordings + nfcSessions == 0
}

/**
 * Writes every saved field-test result to one zip (JSON + CSV) for the share sheet,
 * so results leave the tablet even with no server (email, Drive, USB). Exporting does
 * not change upload status. Test cards and fake names only (notes §11.3): no child data.
 */
class FieldTestExporter @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val mapper: ExportRecordMapper,
    private val gpsDao: GpsTestDao,
    private val nfcDao: NfcTestDao,
    private val routeDao: RouteRecordingDao,
    private val appInfo: AppInfo,
) {
    /** Builds the zip and returns a share intent for it, or null when there is nothing to export. */
    suspend fun export(): Pair<ExportSummary, Intent?> = withContext(Dispatchers.IO) {
        val gpsTests = gpsDao.allTests()
        val nfcSessions = nfcDao.allSessions()
        val recordings = routeDao.completedRecordings()
        val summary = ExportSummary(gpsTests.size, recordings.size, nfcSessions.size)
        if (summary.isEmpty) return@withContext summary to null

        val now = System.currentTimeMillis()
        val gps = gpsTests.map { mapper.gps(it) }
        val routes = recordings.map { mapper.route(it) }
        val nfc = nfcSessions.map { mapper.nfc(it) }
        val bundle = FieldTestExport(
            exportedAt = isoUtc(now),
            device = DeviceInfo(appInfo.deviceModel, appInfo.osVersion, appInfo.versionName),
            gpsTests = gps,
            routeRecordings = routes,
            nfcTests = nfc,
        )

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // keep only the newest export
        val stamp = FILE_STAMP.format(java.time.Instant.ofEpochMilli(now))
        val model = appInfo.deviceModel.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
        val file = File(dir, "tototwende-field-tests-$model-$stamp.zip")

        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("field-tests.json", exportJson.encodeToString(FieldTestExport.serializer(), bundle))
            entry("gps_tests.csv", gpsCsv(gps))
            entry("gps_samples.csv", gpsSamplesCsv(gps))
            entry("route_recordings.csv", routesCsv(routes, recordings.associateBy { it.clientEventId }))
            entry("route_points.csv", routePointsCsv(routes))
            entry("route_stops.csv", routeStopsCsv(routes))
            entry("nfc_tests.csv", nfcCsv(nfc))
            entry("nfc_attempts.csv", nfcAttemptsCsv(nfc))
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        summary to Intent.createChooser(send, null)
    }

    private fun gpsCsv(tests: List<GpsTestRecord>) = Csv(
        listOf(
            "client_event_id", "run_at", "location_label", "tester_name", "result", "fail_reasons", "samples",
            "accuracy_p50_m", "accuracy_p95_m", "accuracy_max_m", "reference_lat", "reference_lng",
            "cep50_m", "cep95_m", "offset_max_m", "device_model", "os_version", "app_version",
        ),
    ).apply {
        tests.forEach {
            row(
                it.clientEventId, it.runAt, it.locationLabel, it.testerName, it.result, it.failReasons.joinToString(";"),
                it.samples, it.accuracyP50M, it.accuracyP95M, it.accuracyMaxM, it.reference?.lat, it.reference?.lng,
                it.cep50M, it.cep95M, it.offsetMaxM, it.device.model, it.device.osVersion, it.device.appVersion,
            )
        }
    }.toString()

    private fun gpsSamplesCsv(tests: List<GpsTestRecord>) =
        Csv(listOf("test_id", "ts", "lat", "lng", "accuracy_m", "speed_mps", "provider")).apply {
            tests.forEach { t -> t.fixes.forEach { row(t.clientEventId, it.ts, it.lat, it.lng, it.accuracyM, it.speedMps, it.provider) } }
        }.toString()

    private fun routesCsv(
        routes: List<RouteRecordingRecord>,
        entities: Map<String, com.eelam.tototwende.core.database.RouteRecordingEntity>,
    ) = Csv(
        listOf(
            "client_event_id", "route_name", "direction", "recorder_name", "started_at", "ended_at", "status",
            "length_m", "raw_points", "shape_points", "simplified_points", "accuracy_p95_m", "under_5m_share",
            "offline_share", "longest_offline_s", "longest_offline_m", "stops",
            "battery_start_pct", "battery_end_pct", "charging_seen", "battery_pct_per_hour",
            "battery_projected_2h_pct", "battery_verdict", "device_model", "os_version", "app_version",
        ),
    ).apply {
        routes.forEach {
            val battery = entities[it.clientEventId]?.batteryDrain()
            row(
                it.clientEventId, it.routeName, it.direction, it.recorderName, it.startedAt, it.endedAt, it.status,
                it.lengthM, it.rawPoints, it.shapePoints, it.shape.size, it.accuracyP95M, it.under5mShare,
                it.offlineShare, it.longestOfflineS, it.longestOfflineM, it.stops.size,
                it.battery.startPct, it.battery.endPct, it.battery.chargingSeen, battery?.pctPerHour,
                battery?.projectedRemainingPct,
                battery?.let { b -> b.notJudgedReason?.let { r -> "not_judged:${r.name.lowercase()}" } ?: b.verdict.name.lowercase() },
                it.device.model, it.device.osVersion, it.device.appVersion,
            )
        }
    }.toString()

    private fun routePointsCsv(routes: List<RouteRecordingRecord>) = Csv(
        listOf(
            "recording_id", "seq", "ts", "lat", "lng", "accuracy_m", "speed_mps", "heading", "network", "signal_level",
            "cell_generation", "signal_dbm",
        ),
    ).apply {
        routes.forEach { r ->
            r.points.forEach {
                row(
                    r.clientEventId, it.seq, it.ts, it.lat, it.lng, it.accuracyM, it.speedMps, it.heading, it.network,
                    it.signalLevel, it.cellGeneration, it.signalDbm,
                )
            }
        }
    }.toString()

    private fun routeStopsCsv(routes: List<RouteRecordingRecord>) =
        Csv(listOf("recording_id", "seq", "name", "marked_at", "lat", "lng", "accuracy_m", "point_seq")).apply {
            routes.forEach { r ->
                r.stops.forEach { row(r.clientEventId, it.seq, it.name, it.markedAt, it.location.lat, it.location.lng, it.accuracyM, it.pointSeq) }
            }
        }.toString()

    private fun nfcCsv(sessions: List<NfcTestRecord>) = Csv(
        listOf(
            "client_event_id", "started_at", "ended_at", "card_label", "tester_name", "conditions", "result",
            "fail_reasons", "target_taps", "attempts", "successful_reads", "failed_reads", "missed", "success_rate",
            "unique_cards", "read_p50_ms", "read_p95_ms", "read_max_ms", "rapid_repeats", "random_uid_cards",
            "device_model", "os_version", "app_version",
        ),
    ).apply {
        sessions.forEach {
            row(
                it.clientEventId, it.startedAt, it.endedAt, it.cardLabel, it.testerName, it.conditions, it.result,
                it.failReasons.joinToString(";"), it.targetTaps, it.attempts, it.successfulReads, it.failedReads,
                it.missed, it.successRate, it.uniqueCards, it.readP50Ms, it.readP95Ms, it.readMaxMs, it.rapidRepeats,
                it.randomUidCards, it.device.model, it.device.osVersion, it.device.appVersion,
            )
        }
    }.toString()

    private fun nfcAttemptsCsv(sessions: List<NfcTestRecord>) =
        Csv(listOf("session_id", "seq", "at", "outcome", "uid", "techs", "sak", "atqa", "read_ms", "error")).apply {
            sessions.forEach { s ->
                s.attemptLog.forEach {
                    row(s.clientEventId, it.seq, it.at, it.outcome, it.uid, it.techs.joinToString(";"), it.sak, it.atqa, it.readMs, it.error)
                }
            }
        }.toString()

    private companion object {
        /** Every field present, null included, so spreadsheet imports see stable columns. */
        val exportJson = Json {
            explicitNulls = true
            encodeDefaults = true
        }

        val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm'Z'").withZone(ZoneOffset.UTC)
    }
}
