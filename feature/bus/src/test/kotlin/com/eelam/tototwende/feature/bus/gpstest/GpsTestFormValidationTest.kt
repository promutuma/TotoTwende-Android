package com.eelam.tototwende.feature.bus.gpstest

import com.eelam.tototwende.core.model.GeoPoint
import com.eelam.tototwende.feature.bus.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsTestFormValidationTest {
    private val valid = GpsTestForm(locationLabel = "School gate", testerName = "Tester")

    @Test
    fun validWithoutReference() {
        val (errors, reference) = validate(valid)
        assertTrue(errors.isEmpty)
        assertNull(reference)
    }

    @Test
    fun parsesReference() {
        val (errors, reference) = validate(valid.copy(referenceLat = " -1.2921 ", referenceLng = "36.8219"))
        assertTrue(errors.isEmpty)
        assertEquals(GeoPoint(-1.2921, 36.8219), reference)
    }

    @Test
    fun requiresLabelAndTester() {
        val (errors, _) = validate(GpsTestForm(locationLabel = " ", testerName = ""))
        assertEquals(R.string.error_required, errors.locationLabel)
        assertEquals(R.string.error_required, errors.testerName)
    }

    @Test
    fun requiresBothCoordinatesOrNeither() {
        val (errors, reference) = validate(valid.copy(referenceLat = "-1.29"))
        assertNull(errors.referenceLat)
        assertEquals(R.string.error_ref_both, errors.referenceLng)
        assertNull(reference)
    }

    @Test
    fun rejectsOutOfRangeAndGarbage() {
        val (errors, _) = validate(valid.copy(referenceLat = "91", referenceLng = "abc"))
        assertEquals(R.string.error_lat, errors.referenceLat)
        assertEquals(R.string.error_lng, errors.referenceLng)
    }
}
