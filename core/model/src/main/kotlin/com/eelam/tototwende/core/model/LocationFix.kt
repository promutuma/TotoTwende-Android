package com.eelam.tototwende.core.model

/**
 * One location fix from the device. [accuracyM] is Android's reported horizontal
 * accuracy: the radius of 68% confidence, in metres. Null when the provider gave none.
 */
data class LocationFix(
    val lat: Double,
    val lng: Double,
    val accuracyM: Double?,
    val speedMps: Double?,
    val bearingDeg: Double?,
    /** GPS time of the fix, Unix milliseconds UTC. */
    val timeEpochMillis: Long,
    val provider: String,
)

data class GeoPoint(val lat: Double, val lng: Double) {
    init {
        require(lat in -90.0..90.0) { "Latitude out of range: $lat" }
        require(lng in -180.0..180.0) { "Longitude out of range: $lng" }
    }
}
