package com.eelam.tototwende.core.model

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

    /** The millisecond timestamp embedded in a v7 UUID. */
    fun timestampOf(uuid: UUID): Long = uuid.mostSignificantBits ushr 16
}
