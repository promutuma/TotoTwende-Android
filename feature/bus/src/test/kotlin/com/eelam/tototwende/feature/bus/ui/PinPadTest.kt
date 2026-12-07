package com.eelam.tototwende.feature.bus.ui

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.eelam.tototwende.feature.bus.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The handler and coordinator PIN pad: digits in order, delete, never the digits shown. */
@RunWith(RobolectricTestRunner::class)
class PinPadTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun keysTypeAndDelete() {
        val typed = StringBuilder()
        compose.setContent {
            PinPad(onDigit = { typed.append(it) }, onDelete = { typed.setLength((typed.length - 1).coerceAtLeast(0)) })
        }
        listOf("1", "0", "9").forEach { compose.onNodeWithText(it).performClick() }
        assertEquals("109", typed.toString())
        compose.onNodeWithContentDescription(context.getString(R.string.pin_delete)).performClick()
        assertEquals("10", typed.toString())
    }

    @Test
    fun dotsSayHowManyNotWhich() {
        compose.setContent { PinDots(length = 6, filled = 2) }
        compose.onNodeWithContentDescription(context.getString(R.string.pin_dots_description, 2, 6)).assertExists()
    }

    @Test
    fun disabledPadIgnoresTaps() {
        var taps = 0
        compose.setContent { PinPad(onDigit = { taps++ }, onDelete = {}, enabled = false) }
        compose.onNodeWithText("5").performClick()
        assertEquals(0, taps)
    }
}
