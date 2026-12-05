package com.eelam.tototwende.feature.bus.route

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.eelam.tototwende.feature.bus.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps route recording alive with the screen off or the app in the background
 * (foreground service of type location, notes §07.2.5). The recording itself lives in
 * [RouteRecorder]; this service only holds the foreground state and stops when it ends.
 */
@AndroidEntryPoint
class RouteRecorderService : Service() {

    @Inject lateinit var recorder: RouteRecorder

    private val scope = MainScope()
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val recording = recorder.state.value as? RecorderState.Recording
        if (recording == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(recording.routeName),
                // Service types exist from Android 10; earlier versions take 0.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
        }.isSuccess
        if (!started) {
            // Not allowed (e.g. location permission revoked). Recording still runs while
            // the app is in front; the screen keeps itself on during recording.
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                recorder.state.first { it !is RecorderState.Recording }
                ServiceCompat.stopForeground(this@RouteRecorderService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        // Not sticky: a restart without the recorder's state would be meaningless.
        // Interrupted recordings are finished from saved points on the next app start.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(routeName: String) = run {
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.notification_channel_field))
                .build(),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            // The app module owns the activity; its launch intent brings the running task forward.
            packageManager.getLaunchIntentForPackage(packageName) ?: Intent(),
            PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_recording_title))
            .setContentText(getString(R.string.notification_recording_text, routeName))
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private companion object {
        /** Bus-mode "trip" channel (notes §07.1.7): trips and route recordings. */
        const val CHANNEL_ID = "trip"
        const val NOTIFICATION_ID = 1001
    }
}
