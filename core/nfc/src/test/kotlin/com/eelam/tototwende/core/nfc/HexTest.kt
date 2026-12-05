package com.eelam.tototwende.core.nfc

import org.junit.Assert.assertEquals
import org.junit.Test

class HexTest {
    @Test
    fun lowercaseZeroPaddedNoSeparators() {
        val bytes = byteArrayOf(0x04, 0xA1.toByte(), 0x0F, 0x00, 0xFF.toByte())
        assertEquals("04a10f00ff", bytes.toHex())
    }
}
