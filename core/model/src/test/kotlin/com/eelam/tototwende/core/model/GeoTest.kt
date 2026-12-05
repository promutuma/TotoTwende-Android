package com.eelam.tototwende.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {
    @Test
    fun zeroForSamePoint() {
        assertEquals(0.0, Geo.distanceMeters(-1.2921, 36.8219, -1.2921, 36.8219), 1e-9)
    }

    @Test
    fun oneMillidegreeOfLatitudeIsAbout111m() {
        assertEquals(111.195, Geo.distanceMeters(-1.2921, 36.8219, -1.2931, 36.8219), 0.01)
    }

    @Test
    fun fiveMetreOffsetNearNairobi() {
        // 5 m north is about 0.000045 degrees of latitude.
        assertEquals(5.0, Geo.distanceMeters(-1.2921, 36.8219, -1.2921 + 0.0000449661, 36.8219), 0.01)
    }
}
