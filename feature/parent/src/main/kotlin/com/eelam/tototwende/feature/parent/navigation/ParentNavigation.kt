package com.eelam.tototwende.feature.parent.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navigation
import com.eelam.tototwende.core.designsystem.TotoTwendeTheme
import com.eelam.tototwende.feature.parent.account.AccountScreen
import com.eelam.tototwende.feature.parent.consent.ConsentScreen
import com.eelam.tototwende.feature.parent.consent.ConsentViewModel
import com.eelam.tototwende.feature.parent.history.HistoryScreen
import com.eelam.tototwende.feature.parent.history.HistoryViewModel
import com.eelam.tototwende.feature.parent.home.ParentHomeScreen
import com.eelam.tototwende.feature.parent.session.AuthState
import com.eelam.tototwende.feature.parent.session.ParentSession
import com.eelam.tototwende.feature.parent.signin.SignInScreen
import com.eelam.tototwende.feature.parent.signin.SignInViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Route of the whole parent graph; the app opens it when the mode is `parent`. */
const val PARENT_GRAPH_ROUTE = "parent"

/** "Parent or guardian" from the chooser, and the per-term re-verification. */
const val PARENT_SIGNIN_ROUTE = "parent_signin"

/** Every parent route starts with this, so the app can pick the light theme for them. */
const val PARENT_ROUTE_PREFIX = "parent"

private object Routes {
    const val SIGNIN = "$PARENT_SIGNIN_ROUTE?${SignInViewModel.ARG_REVERIFY}={${SignInViewModel.ARG_REVERIFY}}"
    const val HOME = "parent/home"
    const val CHILD = "parent/child/{${HistoryViewModel.ARG_STUDENT}}"
    const val CONSENT = "parent/consent?${ConsentViewModel.ARG_STUDENT}={${ConsentViewModel.ARG_STUDENT}}&first={first}"
    const val ACCOUNT = "parent/account"

    fun child(id: String) = "parent/child/$id"

    fun consent(studentId: String? = null, first: Boolean = false) =
        "parent/consent?${ConsentViewModel.ARG_STUDENT}=${studentId.orEmpty()}&first=$first"

    fun signIn(reverify: Boolean) = "$PARENT_SIGNIN_ROUTE?${SignInViewModel.ARG_REVERIFY}=$reverify"
}

/** Lets the graph react to the session: a new term (re-verify) or a sign-out elsewhere. */
@HiltViewModel
class ParentGateViewModel @Inject constructor(session: ParentSession) : ViewModel() {
    val auth = session.auth
}

@Composable
private fun Parent(content: @Composable () -> Unit) = TotoTwendeTheme(content)

/**
 * Sign-in, outside parent mode: the mode is written only when the code is verified
 * (notes 07 §1.2). [onSignedIn] runs after the first privacy notice and consent.
 * [onLeft] runs after sign-out; [onBusTablet] after "Use this device as a school bus tablet".
 */
fun NavGraphBuilder.parentGraph(nav: NavController, onLeft: () -> Unit, onBusTablet: () -> Unit) {
    composable(
        Routes.SIGNIN,
        arguments = listOf(navArgument(SignInViewModel.ARG_REVERIFY) { type = NavType.BoolType; defaultValue = false }),
    ) { entry ->
        val reverify = entry.arguments?.getBoolean(SignInViewModel.ARG_REVERIFY) == true
        Parent {
            SignInScreen(
                onBack = if (reverify) null else ({ nav.popBackStack() }),
                onSignedIn = {
                    if (reverify) {
                        nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                    } else {
                        nav.navigate(Routes.consent(first = true)) { popUpTo(0) { inclusive = true } }
                    }
                },
            )
        }
    }
    navigation(startDestination = Routes.HOME, route = PARENT_GRAPH_ROUTE) {
        composable(Routes.HOME) { entry ->
            Parent {
                AuthGate(nav, entry, onLeft)
                ParentHomeScreen(
                    onChild = { nav.navigate(Routes.child(it)) },
                    onConsent = { nav.navigate(Routes.consent(it)) },
                    onAccount = { nav.navigate(Routes.ACCOUNT) },
                )
            }
        }
        composable(
            Routes.CHILD,
            arguments = listOf(navArgument(HistoryViewModel.ARG_STUDENT) { type = NavType.StringType }),
        ) {
            Parent { HistoryScreen(onBack = { nav.popBackStack() }) }
        }
        composable(
            Routes.CONSENT,
            arguments = listOf(
                navArgument(ConsentViewModel.ARG_STUDENT) { type = NavType.StringType; defaultValue = "" },
                navArgument("first") { type = NavType.BoolType; defaultValue = false },
            ),
        ) { entry ->
            val first = entry.arguments?.getBoolean("first") == true
            Parent {
                ConsentScreen(
                    onDone = {
                        if (first) {
                            nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                        } else {
                            nav.popBackStack()
                        }
                    },
                    onBack = if (first) null else ({ nav.popBackStack() }),
                )
            }
        }
        composable(Routes.ACCOUNT) {
            Parent {
                AccountScreen(
                    onBack = { nav.popBackStack() },
                    onPrivacy = { nav.navigate(Routes.consent()) },
                    onSignedOut = onLeft,
                    onBusTablet = onBusTablet,
                )
            }
        }
    }
}

@Composable
private fun AuthGate(nav: NavController, entry: NavBackStackEntry, onLeft: () -> Unit) {
    val gate: ParentGateViewModel = hiltViewModel(entry)
    val auth by gate.auth.collectAsStateWithLifecycle()
    LaunchedEffect(auth) {
        when (auth) {
            AuthState.REVERIFY -> nav.navigate(Routes.signIn(reverify = true)) { launchSingleTop = true }
            AuthState.NEEDS_SIGN_IN -> nav.navigate(Routes.signIn(reverify = false)) { popUpTo(0) { inclusive = true } }
            AuthState.SIGNED_IN -> Unit
        }
    }
}
