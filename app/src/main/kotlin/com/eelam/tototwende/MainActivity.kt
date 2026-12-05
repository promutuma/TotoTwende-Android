package com.eelam.tototwende

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.eelam.tototwende.core.designsystem.TotoTwendeKioskTheme
import com.eelam.tototwende.navigation.AppNavHost
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // Only the chooser and bus mode exist yet; both use the kiosk theme.
            TotoTwendeKioskTheme {
                AppNavHost()
            }
        }
    }
}
