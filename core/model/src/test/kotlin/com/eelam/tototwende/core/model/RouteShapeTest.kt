package com.eelam.tototwende.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RouteShapeTest {
    private val lat0 = -1.2921
    private val lng0 = 36.8219
    private val mPerDegLat = 111_195.08

    /** A point [north] and [east] metres from the origin. */
    private fun at(north: Double, east: Double) = GeoPoint(
        lat0 + north / mPerDegLat,
        lng0 + east / (mPerDegLat * kotlin.math.cos(Math.toRadians(lat0))),
    )

    private fun point(t: Long, north: Double, east: Double, accuracy: Double? = 4.0, online: Boolean? = true): RoutePoint {
        val g = at(north, east)
        return RoutePoint(t, g.lat, g.lng, accuracy, online)
    }

    @Test
    fun straightRoadWithSmallWobbleSimplifiesToEnds() {
        val line = (0..100).map { at(north = it * 10.0, east = if (it % 2 == 0) 1.5 else -1.5) }
        val simplified = RouteShapes.simplify(line, toleranceM = 5.0)
        assertEquals(listOf(line.first(), line.last()), simplified)
    }

    @Test
    fun keepsTheCornerOfAnLShapedRoute() {
        val north = (0..50).map { at(north = it * 10.0, east = 0.0) }
        val east = (1..50).map { at(north = 500.0, east = it * 10.0) }
        val simplified = RouteShapes.simplify(north + east, toleranceM = 5.0)
        assertEquals(3, simplified.size)
        assertEquals(north.last(), simplified[1])
    }

    @Test
    fun keepsDeviationsAboveToleranceOnly() {
        val points = listOf(at(0.0, 0.0), at(100.0, 4.0), at(200.0, 0.0), at(300.0, 9.0), at(400.0, 0.0))
        // The 9 m bump is kept; then (200, 0) is about 6 m off the new segment (0,0)-(300,9),
        // so it is kept too. The 4 m bump stays under tolerance and goes.
        val simplified = RouteShapes.simplify(points, toleranceM = 5.0)
        assertEquals(listOf(points[0], points[2], points[3], points[4]), simplified)
    }

    @Test
    fun handlesHourLongRecordingsWithoutRecursion() {
        // A recursive implementation would overflow the stack here.
        val zigzag = (0..20_000).map { at(north = it.toDouble(), east = if (it % 2 == 0) 0.0 else 30.0) }
        val simplified = RouteShapes.simplify(zigzag, 5.0)
        assertTrue(simplified.size > 19_000)
        assertEquals(zigzag.first(), simplified.first())
        assertEquals(zigzag.last(), simplified.last())
    }

    @Test
    fun lengthIsSumOfSegments() {
        val points = (0..10).map { at(north = it * 100.0, east = 0.0) }
        assertEquals(1_000.0, RouteShapes.lengthMeters(points), 0.5)
    }

    @Test
    fun summaryDropsInaccurateFixesFromShapeOnly() {
        val points = (0..10).map { point(t = it * 1_000L, north = it * 50.0, east = 0.0) } +
            point(t = 11_000, north = 550.0, east = 300.0, accuracy = 45.0) +
            point(t = 12_000, north = 600.0, east = 0.0, accuracy = null)
        val summary = RouteShapes.summarize(points)
        assertEquals(13, summary.rawPoints)
        assertEquals(11, summary.shapePoints)
        assertEquals(2, summary.droppedInaccurate)
        assertEquals(500.0, summary.lengthM, 0.5)
    }

    @Test
    fun findsOfflineStretchesAndShare() {
        val online = listOf(true, true, false, false, false, true, false, null, false)
        val points = online.mapIndexed { i, o -> point(t = i * 10_000L, north = i * 100.0, east = 0.0, online = o) }
        val stretches = RouteShapes.offlineStretches(points)
        assertEquals(2, stretches.size)
        // First stretch: offline at t=20 s, back online at t=50 s, covering 300 m.
        assertEquals(20_000L, stretches[0].startEpochMillis)
        assertEquals(30_000L, stretches[0].durationMillis)
        assertEquals(300.0, stretches[0].distanceM, 0.5)
        // Second stretch runs to the end of the recording (unknown point does not end it).
        assertEquals(60_000L, stretches[1].startEpochMillis)
        assertEquals(80_000L, stretches[1].endEpochMillis)

        val summary = RouteShapes.summarize(points)
        assertEquals(5.0 / 8.0, summary.offlineShare!!, 1e-9)
        assertEquals(30_000L, summary.longestOffline!!.durationMillis)
    }

    @Test
    fun noConnectivityInfoGivesNullShare() {
        val points = (0..3).map { point(t = it * 1_000L, north = it * 10.0, east = 0.0, online = null) }
        assertNull(RouteShapes.summarize(points).offlineShare)
    }

    @Test
    fun polylineTextRoundTripsUnderDecimalCommaLocale() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val points = listOf(GeoPoint(-1.292123, 36.821987), GeoPoint(-1.3, 36.9))
            val text = PolylineText.encode(points)
            assertEquals("-1.292123,36.821987;-1.300000,36.900000", text)
            assertEquals(points, PolylineText.decode(text))
            assertTrue(PolylineText.decode("").isEmpty())
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun reportsShareOfFixesUnderTheGpsTarget() {
        val accuracies = listOf(3.0, 4.9, 5.0, 8.0, null)
        val points = accuracies.mapIndexed { i, a -> point(i * 1_000L, north = i * 10.0, east = 0.0, accuracy = a) }
        val summary = RouteShapes.summarize(points)
        // 2 of the 4 fixes that report accuracy are strictly under 5 m.
        assertEquals(0.5, summary.underTargetShare!!, 1e-9)
        assertEquals(8.0, summary.accuracyP95M!!, 1e-9)
    }
}
