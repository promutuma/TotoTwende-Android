package com.eelam.tototwende

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.eelam.tototwende.core.designsystem.TotoTwendeKioskTheme
import com.eelam.tototwende.navigation.AppNavHost
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // System launch screen (app icon on navy); fades out into the Compose intro, which
        // starts with the same smiling bus in the middle of the screen.
        installSplashScreen().setOnExitAnimationListener { splash ->
            splash.view.animate()
                .alpha(0f)
                .setDuration(200L)
                .withEndAction { splash.remove() }
                .start()
        }
        super.onCreate(savedInstanceState)
        // Every screen so far is on navy: light status and navigation bar icons whatever the
        // system theme. Parent mode (light theme) will need dark icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            // Only the chooser and bus mode exist yet; both use the kiosk theme.
            TotoTwendeKioskTheme {
                AppNavHost()
            }
        }
    }
}
