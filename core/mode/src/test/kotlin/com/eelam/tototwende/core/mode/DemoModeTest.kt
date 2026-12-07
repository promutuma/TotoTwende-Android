package com.eelam.tototwende.core.mode

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The demo flag outlives the process, so a demo survives the app being closed. */
@RunWith(RobolectricTestRunner::class)
class DemoModeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun startsOffAndPersists() {
        val first = DemoMode(context)
        assertFalse(first.isOn)
        first.set(true)
        assertTrue(first.on.value)
        assertTrue("a new instance reads the stored flag", DemoMode(context).isOn)
        first.set(false)
        assertFalse(DemoMode(context).isOn)
    }
}
