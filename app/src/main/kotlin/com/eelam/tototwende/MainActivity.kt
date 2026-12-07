package com.eelam.tototwende

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.eelam.tototwende.core.designsystem.TotoTwendeKioskTheme
import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.demo.DemoController
import com.eelam.tototwende.feature.bus.BusModeStartup
import com.eelam.tototwende.navigation.AppNavHost
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var modes: ModeStore

    @Inject lateinit var busStartup: BusModeStartup

    @Inject lateinit var demo: DemoController

    /** The stored mode, read once before the first frame (null while DataStore loads). */
    private var startMode by mutableStateOf<AppMode?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // System launch screen (app icon on navy), kept until the stored mode is known so the
        // app never flashes the chooser at a parent or a bus tablet; then it fades out into the
        // Compose intro, which starts with the same smiling bus in the middle of the screen.
        val splash = installSplashScreen()
        splash.setKeepOnScreenCondition { startMode == null }
        splash.setOnExitAnimationListener { view ->
            view.view.animate()
                .alpha(0f)
                .setDuration(200L)
                .withEndAction { view.remove() }
                .start()
        }
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { startMode = modes.current() }
        // The intro, chooser and bus mode are on navy: light bar icons. Parent screens are
        // light; AppNavHost switches the bar icons to dark there (setSystemBars).
        setSystemBars(light = false)
        setContent {
            val mode = startMode ?: return@setContent
            TotoTwendeKioskTheme {
                AppNavHost(
                    startMode = mode,
                    modes = modes,
                    busRevoked = busStartup.revoked,
                    onRevokedSeen = busStartup::acknowledgeRevoked,
                    setSystemBars = ::setSystemBars,
                    demo = demo,
                )
            }
        }
    }

    private var barsLight: Boolean? = null

    /** Dark icons on the light parent screens, light icons on navy everywhere else. */
    fun setSystemBars(light: Boolean) {
        if (barsLight == light) return
        barsLight = light
        val style = if (light) {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        } else {
            SystemBarStyle.dark(Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
