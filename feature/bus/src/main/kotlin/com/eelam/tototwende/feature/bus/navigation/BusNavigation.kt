package com.eelam.tototwende.feature.bus.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import com.eelam.tototwende.feature.bus.gpstest.GpsTestScreen
import com.eelam.tototwende.feature.bus.home.HomeScreen
import com.eelam.tototwende.feature.bus.nfctest.NfcTestScreen
import com.eelam.tototwende.feature.bus.results.ResultsScreen
import com.eelam.tototwende.feature.bus.route.RouteRecordingScreen
import com.eelam.tototwende.feature.bus.settings.UploadSettingsScreen

/** Route of the whole bus-mode graph; the app module navigates here from the chooser. */
const val BUS_GRAPH_ROUTE = "bus"

private object Routes {
    const val HOME = "bus/home"
    const val GPS_TEST = "bus/gps_test"
    const val NFC_TEST = "bus/nfc_test"
    const val ROUTE = "bus/route_recording"
    const val RESULTS = "bus/results"
    const val UPLOAD_SETTINGS = "bus/upload_settings"
}

/** Bus mode (notes §07.2). Nothing here is reachable from parent mode. */
fun NavGraphBuilder.busGraph(nav: NavController) {
    navigation(startDestination = Routes.HOME, route = BUS_GRAPH_ROUTE) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenGpsTest = { nav.navigate(Routes.GPS_TEST) },
                onOpenNfcTest = { nav.navigate(Routes.NFC_TEST) },
                onOpenRouteRecording = { nav.navigate(Routes.ROUTE) { launchSingleTop = true } },
                onOpenResults = { nav.navigate(Routes.RESULTS) },
                // Field-test build: back to the chooser. Real bus mode cannot be left this
                // way (notes §07.1.2: only revoke or coordinator PIN plus school approval).
                onExit = { nav.popBackStack(BUS_GRAPH_ROUTE, inclusive = true) },
            )
        }
        composable(Routes.GPS_TEST) { GpsTestScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.NFC_TEST) { NfcTestScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ROUTE) { RouteRecordingScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.RESULTS) {
            ResultsScreen(
                onBack = { nav.popBackStack() },
                onOpenUploadSettings = { nav.navigate(Routes.UPLOAD_SETTINGS) },
            )
        }
        composable(Routes.UPLOAD_SETTINGS) { UploadSettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
