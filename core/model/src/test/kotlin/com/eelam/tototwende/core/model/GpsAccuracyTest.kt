package com.eelam.tototwende.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GpsAccuracyTest {
    private val ref = GeoPoint(-1.2921, 36.8219)

    private fun fix(accuracy: Double?, northMeters: Double = 0.0) = LocationFix(
        lat = ref.lat + northMeters / 111_195.0,
        lng = ref.lng,
        accuracyM = accuracy,
        speedMps = 0.0,
        bearingDeg = null,
        timeEpochMillis = 0L,
        provider = "fused",
    )

    @Test
    fun passesWhenAccurateWithoutReference() {
        val summary = GpsAccuracy.summarize(List(120) { fix(3.0) }, reference = null)
        assertEquals(GpsTestResult.PASS, summary.result)
        assertEquals(120, summary.samples)
        assertNull(summary.cep95M)
    }

    @Test
    fun failsWhenP95AccuracyIsAtOrAboveThreshold() {
        // 110 good fixes, 10 bad: p95 lands in the bad tail.
        val fixes = List(110) { fix(3.0) } + List(10) { fix(12.0) }
        val summary = GpsAccuracy.summarize(fixes, reference = null)
        assertEquals(GpsTestResult.FAIL, summary.result)
        assertEquals(listOf(GpsTestFailReason.ACCURACY_P95_ABOVE_THRESHOLD), summary.failReasons)
        assertEquals(12.0, summary.accuracyMaxM!!, 0.0)
    }

    @Test
    fun failsOnReferenceOffsetEvenWhenReportedAccuracyLooksGood() {
        // The phone claims 3 m but every fix is 8 m from the surveyed point.
        val summary = GpsAccuracy.summarize(List(120) { fix(3.0, northMeters = 8.0) }, ref)
        assertEquals(GpsTestResult.FAIL, summary.result)
        assertEquals(listOf(GpsTestFailReason.CEP95_ABOVE_THRESHOLD), summary.failReasons)
        assertEquals(8.0, summary.cep95M!!, 0.05)
    }

    @Test
    fun failsWithTooFewSamplesAndIgnoresFixesWithoutAccuracy() {
        val fixes = List(30) { fix(2.0) } + List(50) { fix(null) }
        val summary = GpsAccuracy.summarize(fixes, reference = null)
        assertEquals(30, summary.samples)
        assertEquals(listOf(GpsTestFailReason.TOO_FEW_SAMPLES), summary.failReasons)
    }
}
