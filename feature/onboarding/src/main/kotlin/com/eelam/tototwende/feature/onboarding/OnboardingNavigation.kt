package com.eelam.tototwende.feature.onboarding

import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

/** Start destination of the app: the opening animation. */
const val INTRO_ROUTE = "intro"

private const val HOW_IT_WORKS = "how_it_works"
private const val ARG_FIRST_RUN = "firstRun"

/**
 * Whether "How TotoTwende works" was seen on this device. Plain preferences: one flag,
 * nothing personal. Kept when the field-test chooser shows again on the next cold start.
 */
internal class OnboardingPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("onboarding", Context.MODE_PRIVATE)

    val howItWorksSeen: Boolean get() = prefs.getBoolean(KEY_SEEN, false)

    fun markHowItWorksSeen() = prefs.edit { putBoolean(KEY_SEEN, true) }

    private companion object {
        const val KEY_SEEN = "how_it_works_seen_v1"
    }
}

/**
 * First launch: intro → "How TotoTwende works" (first time only) → chooser. Neither the
 * intro nor the first-run pages stay on the back stack, so Back from the chooser leaves
 * the app. From the chooser the pages open again with a back arrow.
 */
fun NavGraphBuilder.onboardingGraph(nav: NavController, onBusTablet: () -> Unit) {
    composable(INTRO_ROUTE) {
        val context = LocalContext.current
        IntroScreen(
            onFinished = {
                val firstRun = !OnboardingPrefs(context).howItWorksSeen
                nav.navigate(if (firstRun) "$HOW_IT_WORKS?$ARG_FIRST_RUN=true" else CHOOSER_ROUTE) {
                    popUpTo(INTRO_ROUTE) { inclusive = true }
                    launchSingleTop = true
                }
            },
        )
    }
    composable(
        "$HOW_IT_WORKS?$ARG_FIRST_RUN={$ARG_FIRST_RUN}",
        arguments = listOf(navArgument(ARG_FIRST_RUN) { type = NavType.BoolType; defaultValue = false }),
    ) { entry ->
        val context = LocalContext.current
        val firstRun = entry.arguments?.getBoolean(ARG_FIRST_RUN) ?: false
        HowItWorksScreen(
            onDone = {
                OnboardingPrefs(context).markHowItWorksSeen()
                if (firstRun) {
                    nav.navigate(CHOOSER_ROUTE) {
                        popUpTo(entry.destination.id) { inclusive = true }
                        launchSingleTop = true
                    }
                } else {
                    nav.popBackStack()
                }
            },
            onBack = if (firstRun) null else ({ nav.popBackStack() }),
        )
    }
    chooserScreen(onBusTablet = onBusTablet, onHowItWorks = { nav.navigate(HOW_IT_WORKS) { launchSingleTop = true } })
}
