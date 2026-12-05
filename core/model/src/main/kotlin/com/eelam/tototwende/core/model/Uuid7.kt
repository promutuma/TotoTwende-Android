package com.eelam.tototwende.core.model

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/**
 * UUID version 7 (RFC 9562): 48-bit Unix milliseconds, then random bits.
 * Used for every client_event_id (notes §03, §04.1) so devices can create IDs offline
 * and the server can sort and de-duplicate them.
 */
object Uuid7 {
    private val random = SecureRandom()

    fun generate(nowEpochMillis: Long = System.currentTimeMillis()): UUID {
        val timestamp = nowEpochMillis and 0xFFFF_FFFF_FFFFL
        val randA = (random.nextInt() and 0x0FFF).toLong()
        val mostSignificant = (timestamp shl 16) or (0x7L shl 12) or randA
        val leastSignificant = (random.nextLong() and 0x3FFF_FFFF_FFFF_FFFFL) or Long.MIN_VALUE
        return UUID(mostSignificant, leastSignificant)
    }

    fun generateString(nowEpochMillis: Long = System.currentTimeMillis()): String =
        generate(nowEpochMillis).toString()

    /**
     * A v7 UUID derived from [parent] and [name]: same timestamp as the parent, the other
     * bits from SHA-256 of both. The same inputs always give the same ID, so an upload that
     * belongs to a saved record (e.g. a route's connectivity log) keeps one client_event_id
     * across retries without storing it.
     */
    fun derive(parent: String, name: String): String {
        val timestamp = timestampOf(UUID.fromString(parent)) and 0xFFFF_FFFF_FFFFL
        val hash = ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest("$parent/$name".toByteArray(Charsets.UTF_8)))
        val randA = (hash.getShort(0).toLong() and 0x0FFF)
        val mostSignificant = (timestamp shl 16) or (0x7L shl 12) or randA
        val leastSignificant = (hash.getLong(8) and 0x3FFF_FFFF_FFFF_FFFFL) or Long.MIN_VALUE
        return UUID(mostSignificant, leastSignificant).toString()
    }

    /** The millisecond timestamp embedded in a v7 UUID. */
    fun timestampOf(uuid: UUID): Long = uuid.mostSignificantBits ushr 16
}
