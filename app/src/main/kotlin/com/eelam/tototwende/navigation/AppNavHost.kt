package com.eelam.tototwende.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.eelam.tototwende.demo.DemoController
import com.eelam.tototwende.feature.onboarding.DemoBar
import com.eelam.tototwende.feature.onboarding.DemoKind
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.BuildConfig
import com.eelam.tototwende.feature.bus.navigation.BUS_FIELD_TOOLS_ROUTE
import com.eelam.tototwende.feature.bus.navigation.BUS_GRAPH_ROUTE
import com.eelam.tototwende.feature.bus.navigation.BUS_SETUP_ROUTE
import com.eelam.tototwende.feature.bus.navigation.busGraph
import com.eelam.tototwende.feature.bus.navigation.busSetup
import com.eelam.tototwende.feature.bus.ui.BusRevokedDialog
import com.eelam.tototwende.feature.bus.kiosk.BusKioskEffect
import com.eelam.tototwende.feature.bus.ui.LockLandscape
import com.eelam.tototwende.feature.onboarding.CHOOSER_ROUTE
import com.eelam.tototwende.feature.onboarding.INTRO_ROUTE
import com.eelam.tototwende.feature.onboarding.onboardingGraph
import com.eelam.tototwende.feature.parent.navigation.PARENT_GRAPH_ROUTE
import com.eelam.tototwende.feature.parent.navigation.PARENT_ROUTE_PREFIX
import com.eelam.tototwende.feature.parent.navigation.PARENT_SIGNIN_ROUTE
import com.eelam.tototwende.feature.parent.navigation.parentGraph
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop

/**
 * Mode router (notes 07 §1.2). Every cold start opens with the intro animation, then goes
 * where the stored mode says: `parent` → the parent graph, `bus` → the bus graph, unset →
 * "How TotoTwende works" (first launch only) and the chooser. The mode is written only
 * after the parent's code is verified or the tablet's enrolment is accepted, so a setup
 * abandoned halfway lands back on the chooser next time.
 */
@Composable
fun AppNavHost(
    startMode: AppMode,
    modes: ModeStore,
    busRevoked: StateFlow<Boolean>,
    onRevokedSeen: () -> Unit,
    setSystemBars: (light: Boolean) -> Unit,
    demo: DemoController,
) {
    val nav = rememberNavController()
    val demoOn by demo.on.collectAsState()
    val scope = rememberCoroutineScope()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    // Bus mode (and its setup) is a landscape kiosk; locked once for the whole graph so
    // moving between its screens never unlocks and relocks the orientation.
    val busScreen = route == BUS_SETUP_ROUTE || entry?.destination?.hierarchy?.any { it.route == BUS_GRAPH_ROUTE } == true
    if (busScreen) LockLandscape()
    // Kiosk (notes 07 §2.1.3): a real bus tablet is held in the app from the first frame
    // (intro included); not the demo, not the field tests opened from the chooser (mode
    // unset), not parent phones.
    val mode by modes.mode.collectAsState(initial = startMode)
    BusKioskEffect(active = mode == AppMode.BUS && !demoOn)
    val parentScreen = route.startsWith(PARENT_ROUTE_PREFIX)
    // The amber demo bar needs dark status bar icons.
    SideEffect { setSystemBars(parentScreen || demoOn) }

    // A school revoke wipes bus mode while the app is open: back to the chooser (notes 07 §1.3).
    LaunchedEffect(Unit) {
        modes.mode.drop(1).collect { mode ->
            val inBus = nav.currentDestination?.hierarchy?.any { it.route == BUS_GRAPH_ROUTE } == true
            if (mode == AppMode.UNSET && inBus) nav.toChooser()
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (demoOn) {
            DemoBar(onLeave = {
                scope.launch {
                    demo.leave()
                    nav.toChooser()
                }
            })
        }
        NavHost(
            navController = nav,
            startDestination = INTRO_ROUTE,
            // Under the demo bar the status bar is already taken: screens must not pad for it again.
            modifier = Modifier
                .weight(1f)
                .then(if (demoOn) Modifier.consumeWindowInsets(DemoBarInsets) else Modifier),
        ) {
            onboardingGraph(
                nav,
                resumeRoute = {
                    when (startMode) {
                        AppMode.PARENT -> PARENT_GRAPH_ROUTE
                        AppMode.BUS -> BUS_GRAPH_ROUTE
                        AppMode.UNSET -> null
                    }
                },
                onParent = { nav.navigate(PARENT_SIGNIN_ROUTE) { launchSingleTop = true } },
                onBusTablet = { nav.navigate(BUS_SETUP_ROUTE) { launchSingleTop = true } },
                // Field-test builds only (debug, or release with -PfieldTools=true).
                onDemo = if (BuildConfig.DEMO_LINK) (
                    { kind ->
                        demo.start()
                        when (kind) {
                            DemoKind.PARENT -> nav.navigate(PARENT_SIGNIN_ROUTE) { launchSingleTop = true }
                            DemoKind.BUS -> nav.navigate(BUS_SETUP_ROUTE) { launchSingleTop = true }
                        }
                    }
                    ) else null,
                onFieldTests = if (BuildConfig.FIELD_TOOLS_LINK) ({ nav.navigate(BUS_FIELD_TOOLS_ROUTE) { launchSingleTop = true } }) else null,
                chooserNotice = {
                    val revoked by busRevoked.collectAsState()
                    if (revoked) BusRevokedDialog(onDismiss = onRevokedSeen)
                },
            )
            busSetup(nav, onEnrolled = {
                nav.navigate(BUS_GRAPH_ROUTE) { popUpTo(0) { inclusive = true } }
            })
            busGraph(nav)
            parentGraph(
                nav,
                onLeft = { nav.toChooser() },
                onBusTablet = {
                    nav.toChooser()
                    nav.navigate(BUS_SETUP_ROUTE)
                },
            )
        }
    }
}

private fun NavController.toChooser() = navigate(CHOOSER_ROUTE) {
    popUpTo(0) { inclusive = true }
    launchSingleTop = true
}

/** The insets the Demo bar already pads for: the screens below must not pad for them again. */
private val DemoBarInsets: WindowInsets
    @Composable get() = WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)
