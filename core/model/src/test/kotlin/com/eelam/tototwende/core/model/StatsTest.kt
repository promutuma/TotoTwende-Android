package com.eelam.tototwende.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsTest {
    @Test
    fun nearestRankPercentile() {
        val values = (1..100).map { it.toDouble() }
        assertEquals(50.0, Stats.percentile(values, 50.0)!!, 0.0)
        assertEquals(95.0, Stats.percentile(values, 95.0)!!, 0.0)
        assertEquals(1.0, Stats.percentile(values, 0.0)!!, 0.0)
        assertEquals(100.0, Stats.percentile(values, 100.0)!!, 0.0)
        assertNull(Stats.percentile(emptyList(), 50.0))
    }

    @Test
    fun singleValue() {
        assertEquals(7.0, Stats.percentile(listOf(7.0), 95.0)!!, 0.0)
    }
}
