package com.eelam.tototwende.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Uuid7Test {
    @Test
    fun hasVersion7AndRfcVariant() {
        val uuid = Uuid7.generate()
        assertEquals(7, uuid.version())
        assertEquals(2, uuid.variant())
    }

    @Test
    fun embedsTimestamp() {
        val now = 1_798_000_000_123L
        assertEquals(now, Uuid7.timestampOf(Uuid7.generate(now)))
    }

    @Test
    fun sortsByTimeAcrossMilliseconds() {
        val earlier = Uuid7.generateString(1_798_000_000_000L)
        val later = Uuid7.generateString(1_798_000_000_001L)
        assertTrue(earlier < later)
    }

    @Test
    fun isUnique() {
        val ids = (1..10_000).map { Uuid7.generate(1_798_000_000_000L) }.toSet()
        assertEquals(10_000, ids.size)
        assertNotEquals(ids.first(), ids.last())
    }

    @Test
    fun derivedIdIsStableVersion7WithTheParentsTimestamp() {
        val parent = Uuid7.generateString(1_798_000_000_123L)
        val a = Uuid7.derive(parent, "connectivity/0")
        assertEquals(a, Uuid7.derive(parent, "connectivity/0"))
        assertNotEquals(a, Uuid7.derive(parent, "connectivity/1"))
        assertNotEquals(parent, a)
        val uuid = java.util.UUID.fromString(a)
        assertEquals(7, uuid.version())
        assertEquals(2, uuid.variant())
        assertEquals(1_798_000_000_123L, Uuid7.timestampOf(uuid))
    }
}
