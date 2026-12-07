package com.eelam.tototwende.feature.bus.trip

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
import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.database.bus.BusPingEntity
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.session.BusSession
import com.eelam.tototwende.feature.bus.sync.BusSyncScheduler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * "Trip in progress" (notes 07 §2.5): a foreground service of type location for the
 * length of a trip. Fixes every `ping_interval_s` (5 s) at high accuracy go to the
 * encrypted queue and to [LocationTracker] (best fix per tap, movement lock). Uploads
 * are requested every 10 s while moving and every 30 s while stationary.
 */
@AndroidEntryPoint
class TripService : Service() {
    @Inject lateinit var location: LocationSource

    @Inject lateinit var tracker: LocationTracker

    @Inject lateinit var databases: BusDatabaseProvider

    @Inject lateinit var session: BusSession

    @Inject lateinit var sync: BusSyncScheduler

    private val scope = MainScope()
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
        }.isSuccess
        if (!started || !location.hasPermission()) {
            // Taps still work while the app is in front; trips just carry no fixes.
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) job = scope.launch(Dispatchers.Default) { track() }
        return START_STICKY
    }

    private suspend fun track() {
        // A wipe (school revoke, demo left) replaces the database: stop rather than write
        // this trip's fixes into the new one.
        val generation = databases.generation
        val trip = databases.db.trips().active() ?: run {
            stopSelf()
            return
        }
        val intervalMs = (session.config.value?.pingIntervalS ?: 5).coerceIn(1, 60) * 1000L
        var lastUpload = 0L
        location.fixes(intervalMs)
            .catch { /* permission revoked mid-trip: stop collecting, keep the trip */ }
            .collect { fix ->
                if (databases.generation != generation) {
                    stopSelf()
                    return@collect
                }
                val now = System.currentTimeMillis()
                tracker.onFix(fix, now)
                val accuracy = fix.accuracyM ?: return@collect
                // The server drops fixes over 100 m; don't queue them.
                if (accuracy <= 100) {
                    databases.db.pings().insert(
                        BusPingEntity(
                            tripId = trip.id,
                            ts = fix.timeEpochMillis,
                            lat = fix.lat,
                            lng = fix.lng,
                            accuracyM = accuracy,
                            speedMps = fix.speedMps,
                            heading = fix.bearingDeg,
                            provider = fix.provider,
                        ),
                    )
                }
                val every = if ((fix.speedMps ?: 0.0) >= 1.0) 10_000L else 30_000L
                if (now - lastUpload >= every) {
                    lastUpload = now
                    sync.requestSync()
                }
            }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification() = run {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.notification_channel_field))
                .build(),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            packageManager.getLaunchIntentForPackage(packageName) ?: Intent(),
            PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.trip_notification_title))
            .setContentText(getString(R.string.trip_notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private companion object {
        /** Bus-mode "trip" channel (notes 07 §1.7), shared with route recording. */
        const val CHANNEL_ID = "trip"
        const val NOTIFICATION_ID = 1002
    }
}
