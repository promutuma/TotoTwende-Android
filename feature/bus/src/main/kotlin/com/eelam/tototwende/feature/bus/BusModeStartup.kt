package com.eelam.tototwende.feature.bus

import com.eelam.tototwende.feature.bus.sync.UploadSettings
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.DefaultLifecycleObserver
import dagger.hilt.android.qualifiers.ApplicationContext
import com.eelam.tototwende.feature.bus.kiosk.BusKiosk
import com.eelam.tototwende.core.mode.DemoMode
import android.content.Context
import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.feature.bus.di.ApplicationScope
import com.eelam.tototwende.feature.bus.route.RouteRecorder
import com.eelam.tototwende.feature.bus.session.BusRuntime
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Called once from Application.onCreate by the app module. */
class BusModeStartup @Inject internal constructor(
    private val routeRecorder: RouteRecorder,
    private val uploads: UploadScheduler,
    private val modes: ModeStore,
    private val runtime: BusRuntime,
    private val session: BusSession,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:ApplicationContext private val context: Context,
    private val demo: DemoMode,
    private val settings: UploadSettings,
) {
    fun onAppStart() {
        // Before any screen opens: a tablet no longer enrolled (wiped, then restarted) stops
        // being able to open TotoTwende as its home app, and shows its own launcher instead.
        if (settings.target.value == null) BusKiosk.setHomeAliasEnabled(context, false)
        // A recording still marked "recording" means the process died mid-ride.
        routeRecorder.recoverInterrupted()
        // Anything saved but not uploaded goes as soon as there is a network.
        uploads.requestUpload()
        // Heartbeats, roster refresh and queue sync run only while the app is in bus mode.
        scope.launch {
            modes.mode.distinctUntilChanged().collect { mode ->
                if (mode == AppMode.BUS) runtime.start() else runtime.stop()
                // A real bus tablet may be made to open TotoTwende after a reboot (home app);
                // parent phones and the demo never offer it.
                withContext(Dispatchers.Main) {
                    if (mode == AppMode.BUS && !demo.isOn) BusKiosk.setHomeAliasEnabled(context, true) else disableHomeAliasWhenHidden()
                }
            }
        }
    }

    /**
     * Turning the home entry off closes a screen opened through it, which would hide the
     * chooser's "removed by the school" message. So it waits until the app leaves the screen.
     */
    private fun disableHomeAliasWhenHidden() {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            BusKiosk.setHomeAliasEnabled(context, false)
            return
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                lifecycle.removeObserver(this)
                scope.launch {
                    if (modes.current() != AppMode.BUS) BusKiosk.setHomeAliasEnabled(context, false)
                }
            }
        })
    }

    /** True after the school revoked this tablet (shown once on the chooser). */
    val revoked: StateFlow<Boolean> get() = session.wiped

    /**
     * The "removed by the school" message was read. If TotoTwende was the tablet's home app
     * it stops being one now; that closes this screen and the tablet's own launcher shows.
     */
    fun acknowledgeRevoked() {
        session.acknowledgeWipe()
        scope.launch {
            if (modes.current() != AppMode.BUS) withContext(Dispatchers.Main) { BusKiosk.setHomeAliasEnabled(context, false) }
        }
    }
}
