package com.eelam.tototwende.feature.bus

import com.eelam.tototwende.feature.bus.route.RouteRecorder
import com.eelam.tototwende.feature.bus.sync.UploadScheduler
import javax.inject.Inject

/** Called once from Application.onCreate by the app module. */
class BusModeStartup @Inject internal constructor(
    private val routeRecorder: RouteRecorder,
    private val uploads: UploadScheduler,
) {
    fun onAppStart() {
        // A recording still marked "recording" means the process died mid-ride.
        routeRecorder.recoverInterrupted()
        // Anything saved but not uploaded goes as soon as there is a network.
        uploads.requestUpload()
    }
}
