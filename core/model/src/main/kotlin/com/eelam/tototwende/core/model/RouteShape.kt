package com.eelam.tototwende.core.model

import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Route recording (notes §07.2.7, §11.3): 1 Hz fixes along the route, simplified with
 * Douglas-Peucker at 5 m, plus connectivity along the way.
 */
data class RouteRecordingConfig(
    val sampleIntervalMillis: Long = 1_000,
    /** Douglas-Peucker tolerance (notes §07.2.7). */
    val simplifyToleranceM: Double = 5.0,
    /** Fixes less accurate than this are kept in the raw log but left out of the shape. */
    val maxShapeAccuracyM: Double = 20.0,
    /** "Mark stop" uses the latest fix only if it is at most this old. */
    val stopFixMaxAgeMillis: Long = 10_000,
    /** Field-test GPS target (notes §11.3): the route drive reports the share of fixes under it. */
    val gpsTargetM: Double = 5.0,
)

/** One recorded fix with the network state at that moment. */
data class RoutePoint(
    val timeEpochMillis: Long,
    val lat: Double,
    val lng: Double,
    val accuracyM: Double?,
    /** Whether the tablet had an internet-capable network; null if unknown. */
    val online: Boolean?,
)

data class OfflineStretch(
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val distanceM: Double,
) {
    val durationMillis: Long get() = endEpochMillis - startEpochMillis
}

data class RouteShapeSummary(
    val rawPoints: Int,
    val shapePoints: Int,
    val droppedInaccurate: Int,
    val simplified: List<GeoPoint>,
    /** Length along the accurate (unsimplified) fixes, metres. */
    val lengthM: Double,
    /** Share of fixes with no network, among fixes where it was known; null if none known. */
    val offlineShare: Double?,
    val longestOffline: OfflineStretch?,
    /** 95th percentile of reported accuracy over all fixes that have one. */
    val accuracyP95M: Double?,
    /** Share of fixes reporting accuracy under [RouteRecordingConfig.gpsTargetM]; null if none report it. */
    val underTargetShare: Double?,
)

object RouteShapes {

    fun summarize(points: List<RoutePoint>, config: RouteRecordingConfig = RouteRecordingConfig()): RouteShapeSummary {
        val accurate = points.filter { it.accuracyM != null && it.accuracyM <= config.maxShapeAccuracyM }
        val geo = accurate.map { GeoPoint(it.lat, it.lng) }
        val known = points.mapNotNull { it.online }
        val accuracies = points.mapNotNull { it.accuracyM }
        return RouteShapeSummary(
            rawPoints = points.size,
            shapePoints = accurate.size,
            droppedInaccurate = points.size - accurate.size,
            simplified = simplify(geo, config.simplifyToleranceM),
            lengthM = lengthMeters(geo),
            offlineShare = if (known.isEmpty()) null else known.count { !it }.toDouble() / known.size,
            longestOffline = offlineStretches(points).maxByOrNull { it.durationMillis },
            accuracyP95M = Stats.percentile(accuracies, 95.0),
            underTargetShare = if (accuracies.isEmpty()) {
                null
            } else {
                accuracies.count { it < config.gpsTargetM }.toDouble() / accuracies.size
            },
        )
    }

    fun lengthMeters(points: List<GeoPoint>): Double =
        points.zipWithNext { a, b -> Geo.distanceMeters(a.lat, a.lng, b.lat, b.lng) }.sum()

    /**
     * Runs of fixes with no network. A stretch lasts from its first offline fix until the
     * next online fix (or its last fix if the recording ended offline).
     */
    fun offlineStretches(points: List<RoutePoint>): List<OfflineStretch> {
        val stretches = mutableListOf<OfflineStretch>()
        var start = -1
        fun close(endExclusive: Int) {
            val run = points.subList(start, endExclusive)
            val end = points.getOrNull(endExclusive)?.timeEpochMillis ?: run.last().timeEpochMillis
            val path = run.map { GeoPoint(it.lat, it.lng) } +
                listOfNotNull(points.getOrNull(endExclusive)?.let { GeoPoint(it.lat, it.lng) })
            stretches += OfflineStretch(run.first().timeEpochMillis, end, lengthMeters(path))
            start = -1
        }
        points.forEachIndexed { i, p ->
            when {
                p.online == false && start == -1 -> start = i
                p.online == true && start != -1 -> close(i)
            }
        }
        if (start != -1) close(points.size)
        return stretches
    }

    /**
     * Douglas-Peucker simplification with [toleranceM] in metres. Iterative, so hour-long
     * recordings (3,600+ fixes) cannot overflow the stack. Keeps first and last points.
     */
    fun simplify(points: List<GeoPoint>, toleranceM: Double): List<GeoPoint> {
        if (points.size < 3) return points
        val origin = points.first()
        val metresPerDegLat = Math.toRadians(1.0) * EARTH_RADIUS_M
        val metresPerDegLng = metresPerDegLat * cos(Math.toRadians(origin.lat))
        val xs = DoubleArray(points.size) { (points[it].lng - origin.lng) * metresPerDegLng }
        val ys = DoubleArray(points.size) { (points[it].lat - origin.lat) * metresPerDegLat }

        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.lastIndex)
        while (stack.isNotEmpty()) {
            val (first, last) = stack.removeLast()
            var maxDistance = 0.0
            var index = -1
            for (i in first + 1 until last) {
                val d = segmentDistance(xs[i], ys[i], xs[first], ys[first], xs[last], ys[last])
                if (d > maxDistance) {
                    maxDistance = d
                    index = i
                }
            }
            if (index != -1 && maxDistance > toleranceM) {
                keep[index] = true
                stack.addLast(first to index)
                stack.addLast(index to last)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    /** Distance from (px, py) to the segment (ax, ay)-(bx, by), all in metres. */
    private fun segmentDistance(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val lengthSq = dx * dx + dy * dy
        if (lengthSq == 0.0) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lengthSq).coerceIn(0.0, 1.0)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    private const val EARTH_RADIUS_M = 6_371_008.8
}

/**
 * Compact text form of a polyline for local storage: "lat,lng;lat,lng" with 6 decimals
 * (about 0.1 m). Always Locale.ROOT, so a device language with decimal commas cannot
 * corrupt it. The upload format (likely GeoJSON) is set by the API contract.
 */
object PolylineText {
    fun encode(points: List<GeoPoint>): String =
        points.joinToString(";") { String.format(Locale.ROOT, "%.6f,%.6f", it.lat, it.lng) }

    fun decode(text: String): List<GeoPoint> =
        if (text.isBlank()) {
            emptyList()
        } else {
            text.split(';').map { pair ->
                val (lat, lng) = pair.split(',')
                GeoPoint(lat.toDouble(), lng.toDouble())
            }
        }
}

