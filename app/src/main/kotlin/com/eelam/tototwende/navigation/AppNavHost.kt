package com.eelam.tototwende.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.eelam.tototwende.feature.bus.navigation.BUS_GRAPH_ROUTE
import com.eelam.tototwende.feature.bus.navigation.busGraph
import com.eelam.tototwende.feature.bus.ui.LockLandscape
import com.eelam.tototwende.feature.onboarding.INTRO_ROUTE
import com.eelam.tototwende.feature.onboarding.onboardingGraph

/**
 * Mode router (notes §07.1.2). Every cold start opens with the intro animation, then
 * "How TotoTwende works" (first launch only), then the chooser. Field-test build: the
 * mode is not stored yet, so the chooser shows on every cold start. Real builds read the mode from core/mode
 * (DataStore) first and start in the parent or bus graph; it is written only after
 * OTP verification or a successful enrolment.
 */
@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    // Bus mode is a landscape kiosk; locked once for the whole graph so moving between
    // its screens never unlocks and relocks the orientation.
    if (entry?.destination?.hierarchy?.any { it.route == BUS_GRAPH_ROUTE } == true) LockLandscape()

    NavHost(navController = nav, startDestination = INTRO_ROUTE) {
        onboardingGraph(nav, onBusTablet = { nav.navigate(BUS_GRAPH_ROUTE) })
        busGraph(nav)
    }
}
