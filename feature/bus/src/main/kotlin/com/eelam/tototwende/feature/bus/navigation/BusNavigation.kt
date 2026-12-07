package com.eelam.tototwende.feature.bus.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import com.eelam.tototwende.feature.bus.cards.CardIssueScreen
import com.eelam.tototwende.feature.bus.gpstest.GpsTestScreen
import com.eelam.tototwende.feature.bus.home.HomeScreen
import com.eelam.tototwende.feature.bus.nfctest.NfcTestScreen
import com.eelam.tototwende.feature.bus.results.ResultsScreen
import com.eelam.tototwende.feature.bus.route.RouteRecordingScreen
import com.eelam.tototwende.feature.bus.settings.UploadSettingsScreen
import com.eelam.tototwende.feature.bus.setup.BusSetupScreen
import com.eelam.tototwende.feature.bus.trip.BusHomeScreen
import com.eelam.tototwende.feature.bus.trip.DiagnosticsScreen
import com.eelam.tototwende.feature.bus.trip.EndTripScreen
import com.eelam.tototwende.feature.bus.trip.ManifestScreen
import com.eelam.tototwende.feature.bus.trip.TripScreen

/** Route of the whole bus-mode graph; the app opens it when the mode is `bus`. */
const val BUS_GRAPH_ROUTE = "bus"

/** The "School bus tablet" procedure from the chooser (device check + enrolment). */
const val BUS_SETUP_ROUTE = "bus_setup"

/** Field-test tools (GPS, NFC, route recording, results). Work without enrolment. */
const val BUS_FIELD_TOOLS_ROUTE = "bus/field_tools"

private object Routes {
    const val HOME = "bus/home"
    const val TRIP = "bus/trip"
    const val MANIFEST = "bus/manifest"
    const val END = "bus/end"
    const val DIAGNOSTICS = "bus/diagnostics"
    const val FIELD_TOOLS = BUS_FIELD_TOOLS_ROUTE
    const val GPS_TEST = "bus/gps_test"
    const val NFC_TEST = "bus/nfc_test"
    const val ROUTE = "bus/route_recording"
    const val RESULTS = "bus/results"
    const val UPLOAD_SETTINGS = "bus/upload_settings"
    const val CARD_ISSUE = "bus/card_issue"
}

/**
 * The bus procedure, outside bus mode: bus mode is written only when enrolment succeeds
 * (notes 07 §1.2), then [onEnrolled] opens the bus graph.
 */
fun NavGraphBuilder.busSetup(nav: NavController, onEnrolled: () -> Unit) {
    composable(BUS_SETUP_ROUTE) {
        BusSetupScreen(onCancel = { nav.popBackStack() }, onEnrolled = onEnrolled)
    }
}

/**
 * Bus mode (notes 07 §2). Nothing here is reachable from parent mode, and bus mode can't
 * be left from here: only a school revoke (wipe) returns to the chooser (notes 07 §1.3).
 */
fun NavGraphBuilder.busGraph(nav: NavController) {
    navigation(startDestination = Routes.HOME, route = BUS_GRAPH_ROUTE) {
        composable(Routes.HOME) {
            BusHomeScreen(
                onTripRunning = { nav.navigate(Routes.TRIP) { launchSingleTop = true } },
                onFieldTools = { nav.navigate(Routes.FIELD_TOOLS) },
                onDiagnostics = { nav.navigate(Routes.DIAGNOSTICS) },
            )
        }
        composable(Routes.TRIP) {
            TripScreen(
                onManifest = { nav.navigate(Routes.MANIFEST) },
                onEndTrip = { nav.navigate(Routes.END) },
                onTripGone = { nav.popBackStack(Routes.HOME, inclusive = false) },
            )
        }
        composable(Routes.MANIFEST) { ManifestScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.END) {
            EndTripScreen(onBack = { nav.popBackStack() }, onEnded = { nav.popBackStack(Routes.HOME, inclusive = false) })
        }
        composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.FIELD_TOOLS) {
            HomeScreen(
                onOpenGpsTest = { nav.navigate(Routes.GPS_TEST) },
                onOpenNfcTest = { nav.navigate(Routes.NFC_TEST) },
                onOpenRouteRecording = { nav.navigate(Routes.ROUTE) { launchSingleTop = true } },
                onOpenResults = { nav.navigate(Routes.RESULTS) },
                onOpenCardIssue = { nav.navigate(Routes.CARD_ISSUE) },
                onExit = { nav.popBackStack() },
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
        composable(Routes.CARD_ISSUE) { CardIssueScreen(onBack = { nav.popBackStack() }) }
    }
}
