// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.remaply.maps.navigation.NavigationState
import com.remaply.maps.navigation.NavigationStatus
import com.remaply.maps.util.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the trip going while the app is in the background: a foreground service of type
 * `location`, with an ongoing notification showing the next turn. Tapping it opens the app; *End*
 * ends the trip. Started and stopped by [NavigationSession].
 */
class NavigationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_END) {
            NavigationSession.end()
            return START_NOT_STICKY
        }
        if (!foreground) {
            val navigator = NavigationSession.navigator
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(navigator.state.value), locationType())
            } catch (e: Exception) {
                // Android refused (no location permission any more, or the app is not in the
                // foreground): guidance carries on while the app is open, as without the service.
                Log.w(TAG, "Background navigation unavailable", e)
                stopSelf()
                return START_NOT_STICKY
            }
            foreground = true
            scope.launch {
                navigator.state
                    .map { Content.of(it) }
                    .distinctUntilChanged()
                    .collect { content ->
                        if (content == null) stopSelf() else notify(content)
                    }
            }
        }
        // Not restarted by Android: the trip lives in this process and ends with it.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun locationType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0

    private fun notify(content: Content) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            try {
                NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, build(content))
            } catch (_: SecurityException) {
                // Notification permission withdrawn meanwhile: the service runs on without it.
            }
        }
    }

    private fun notification(state: NavigationState) = build(Content.of(state) ?: Content("Navigating", "", false))

    private fun build(content: Content) = NotificationCompat.Builder(this, channel(this))
        .setSmallIcon(R.drawable.remaply_ic_navigation)
        .setContentTitle(content.title)
        .setContentText(content.text)
        .setOngoing(!content.arrived)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(openApp())
        .addAction(0, "End", PendingIntent.getService(
            this,
            1,
            Intent(this, NavigationService::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ))
        .build()

    /** Brings the app's task back to the front, where the navigation screen is. */
    private fun openApp(): PendingIntent? {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        launch.setPackage(null)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** What the notification says; null when no trip is on. */
    private data class Content(val title: String, val text: String, val arrived: Boolean) {
        companion object {
            fun of(state: NavigationState): Content? = when {
                !state.isActive -> null
                state.status == NavigationStatus.ARRIVED ->
                    Content(state.destinations.lastOrNull()?.label ?: "Destination", "You have arrived.", arrived = true)
                state.status == NavigationStatus.REROUTING -> Content("Finding a new route…", remaining(state), false)
                state.isWaitingForLocation -> Content("Finding your location…", remaining(state), false)
                else -> {
                    val title = state.bannerTitle.ifEmpty { "Navigating" }
                    val distance = if (state.nextStep != null) "${Format.maneuverDistance(state.distanceToNextStepM)} · " else ""
                    Content(distance + title, remaining(state), false)
                }
            }

            private fun remaining(state: NavigationState) =
                "${Format.duration(state.durationRemainingS)} · ${Format.distance(state.distanceRemainingM)} to go"
        }
    }

    internal companion object {
        private const val TAG = "RemaplyMaps"
        private const val CHANNEL_ID = "remaply_navigation"
        private const val NOTIFICATION_ID = 0x52454d41 // "REMA"
        private const val ACTION_END = "com.remaply.maps.action.END_NAVIGATION"

        /** Start the service, while the app is in the foreground. False when Android refused. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, NavigationService::class.java))
            true
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException (app in the background) or a missing
            // manifest entry, when the app removed it.
            Log.w(TAG, "Background navigation unavailable", e)
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NavigationService::class.java))
        }

        private fun channel(context: Context): String {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                // Low importance: updated every second, so no sound or pop-up. The voice speaks.
                val channel = NotificationChannel(CHANNEL_ID, "Navigation", NotificationManager.IMPORTANCE_LOW)
                channel.description = "Turn-by-turn guidance while the app is in the background"
                channel.setShowBadge(false)
                manager.createNotificationChannel(channel)
            }
            return CHANNEL_ID
        }
    }
}
