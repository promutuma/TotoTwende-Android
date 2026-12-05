package com.eelam.tototwende.core.model

/**
 * GPS accuracy test (notes §07.2.7, proposal §6: "an in-app accuracy check and a stated
 * result per school"). Pass if p95 of reported accuracy < threshold AND, when a known
 * reference point is given, CEP95 (95th percentile distance from it) < threshold.
 */
data class GpsTestConfig(
    val durationSeconds: Int = 120,
    val sampleIntervalMillis: Long = 1_000,
    val thresholdMeters: Double = 5.0,
    /** Fewer usable fixes than this means the test cannot be judged and fails. */
    val minSamples: Int = 60,
)

enum class GpsTestResult { PASS, FAIL }

enum class GpsTestFailReason {
    TOO_FEW_SAMPLES,
    ACCURACY_P95_ABOVE_THRESHOLD,
    CEP95_ABOVE_THRESHOLD,
}

data class GpsAccuracySummary(
    val samples: Int,
    val accuracyP50M: Double?,
    val accuracyP95M: Double?,
    val accuracyMaxM: Double?,
    /** Distances from the reference point; null when no reference was given. */
    val cep50M: Double?,
    val cep95M: Double?,
    val offsetMaxM: Double?,
    val result: GpsTestResult,
    val failReasons: List<GpsTestFailReason>,
)

object GpsAccuracy {

    fun summarize(
        fixes: List<LocationFix>,
        reference: GeoPoint?,
        config: GpsTestConfig = GpsTestConfig(),
    ): GpsAccuracySummary {
        val usable = fixes.filter { it.accuracyM != null }
        val accuracies = usable.mapNotNull { it.accuracyM }
        val offsets = reference?.let { ref -> usable.map { Geo.distanceMeters(it, ref) } }

        val p50 = Stats.percentile(accuracies, 50.0)
        val p95 = Stats.percentile(accuracies, 95.0)
        val cep50 = offsets?.let { Stats.percentile(it, 50.0) }
        val cep95 = offsets?.let { Stats.percentile(it, 95.0) }

        val reasons = buildList {
            if (usable.size < config.minSamples) add(GpsTestFailReason.TOO_FEW_SAMPLES)
            if (p95 == null || p95 >= config.thresholdMeters) {
                add(GpsTestFailReason.ACCURACY_P95_ABOVE_THRESHOLD)
            }
            if (reference != null && (cep95 == null || cep95 >= config.thresholdMeters)) {
                add(GpsTestFailReason.CEP95_ABOVE_THRESHOLD)
            }
        }

        return GpsAccuracySummary(
            samples = usable.size,
            accuracyP50M = p50,
            accuracyP95M = p95,
            accuracyMaxM = accuracies.maxOrNull(),
            cep50M = cep50,
            cep95M = cep95,
            offsetMaxM = offsets?.maxOrNull(),
            result = if (reasons.isEmpty()) GpsTestResult.PASS else GpsTestResult.FAIL,
            failReasons = reasons,
        )
    }
}
