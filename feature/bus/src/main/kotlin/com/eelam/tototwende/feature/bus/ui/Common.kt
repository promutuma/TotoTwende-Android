package com.eelam.tototwende.feature.bus.ui

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import com.eelam.tototwende.core.designsystem.ClockPill
import com.eelam.tototwende.core.designsystem.KioskTopBar
import com.eelam.tototwende.feature.bus.R

/**
 * Bus-mode top bar (mockup .tbar): back button or brand mark, title, status pills, the
 * clock, and the navy "BUS MODE" badge every bus-mode screen shows (handbook §9.3).
 */
@Composable
fun BusTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    pills: @Composable RowScope.() -> Unit = {},
) {
    KioskTopBar(
        title = title,
        onBack = onBack,
        backLabel = stringResource(R.string.nav_back),
        badge = stringResource(R.string.bus_mode_badge),
    ) {
        pills()
        ClockPill()
    }
}

/** Keeps the display on while this composable is shown (GPS tests, route recording). */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * Bus mode is a landscape kiosk (mockups: "kiosk, landscape"). Locks to landscape, either
 * way up, while bus mode is shown; the shared chooser and parent mode stay free.
 */
@SuppressLint("SourceLockedOrientationActivity")
@Composable
fun LockLandscape() {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val previous = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity.requestedOrientation = previous }
    }
}
