package com.eelam.tototwende.feature.parent.signin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsCodeTest {
    @Test
    fun findsTheCodeAndIgnoresTheHashLine() {
        assertEquals("482913", SmsCode.extract("TotoTwende: your code is 482913. It expires in 10 minutes.\nAb123456Cd+"))
        assertEquals("482913", SmsCode.extract("Msimbo wako wa TotoTwende ni 482913.\nFA+9qCX9VSu"))
    }

    @Test
    fun aHashLineWithSixDigitsIsNotTheCode() {
        assertNull(SmsCode.extract("TotoTwende code expired.\nab123456cdX"))
    }

    @Test
    fun longerNumbersAreNotCodes() {
        assertNull(SmsCode.extract("Call 0712345678 for help."))
    }
}
