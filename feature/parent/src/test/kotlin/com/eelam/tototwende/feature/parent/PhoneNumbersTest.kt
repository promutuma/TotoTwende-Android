package com.eelam.tototwende.feature.parent

import com.eelam.tototwende.feature.parent.data.PhoneNumbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNumbersTest {
    @Test
    fun `Kenyan local forms become E164`() {
        listOf("0712345678", "0712 345 678", "712345678", "254712345678", "+254 712 345 678", "+254-712-345-678").forEach {
            assertEquals(it, "+254712345678", PhoneNumbers.normalize(it))
        }
        assertEquals("+254110123456", PhoneNumbers.normalize("0110123456"))
    }

    @Test
    fun `other countries need a plus, junk is refused`() {
        assertEquals("+447700900123", PhoneNumbers.normalize("+44 7700 900123"))
        assertNull(PhoneNumbers.normalize("12345"))
        assertNull(PhoneNumbers.normalize(""))
        assertNull(PhoneNumbers.normalize("+0123456789"))
        assertNull(PhoneNumbers.normalize("07123"))
    }

    @Test
    fun `masking shows the country code, first digit and last three`() {
        assertEquals("+254 7•• ••• 678", PhoneNumbers.mask("+254712345678"))
    }
}
