package com.eelam.tototwende.feature.onboarding

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Demo bar and the chooser's demo and field-test links (Compose on the JVM). */
@RunWith(RobolectricTestRunner::class)
class DemoUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    @Test
    fun leaveDemoAsksFirst() {
        var left = 0
        compose.setContent { DemoBar(onLeave = { left++ }) }

        compose.onNodeWithText(text(R.string.demo_bar)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.demo_leave)).performClick()
        compose.onNodeWithText(text(R.string.demo_leave_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.demo_stay)).performClick()
        assertEquals("Stay keeps the demo", 0, left)

        compose.onNodeWithText(text(R.string.demo_leave)).performClick()
        // The dialog's button has the same words as the bar's: the last one is the dialog's.
        val buttons = compose.onAllNodesWithText(text(R.string.demo_leave_confirm))
        buttons[buttons.fetchSemanticsNodes().size - 1].performClick()
        assertEquals(1, left)
    }

    @Test
    fun chooserHidesDemoAndFieldTestsInAPlainRelease() {
        compose.setContent { ChooserScreen(onParent = {}, onBusTablet = {}, onHowItWorks = {}) }
        assertEquals(0, compose.onAllNodesWithText(text(R.string.chooser_demo)).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(text(R.string.chooser_field_tests)).fetchSemanticsNodes().size)
    }

    @Test
    fun chooserDemoLinkOffersBothModes() {
        var picked: DemoKind? = null
        compose.setContent {
            ChooserScreen(onParent = {}, onBusTablet = {}, onHowItWorks = {}, onFieldTests = {}, onDemo = { picked = it })
        }
        compose.onNodeWithText(text(R.string.chooser_field_tests)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(text(R.string.chooser_demo)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.demo_bus)).performClick()
        assertEquals(DemoKind.BUS, picked)
    }
}
