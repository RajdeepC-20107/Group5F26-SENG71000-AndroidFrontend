package com.example.driverkarma.classes

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.driverkarma.MainActivity
import com.example.driverkarma.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps a drive recording while the app is in the background and shows an ongoing
 * notification with the drive's running time, distance and a red progress bar.
 * On Android 16+ the notification is a Live Update, so the timer also sits in a chip
 * in the status bar while the app is closed.
 *
 * Without a foreground service Android only delivers a few location updates an hour
 * to an app that isn't on screen, so a drive recorded with the app minimized would
 * be missing most of its points.
 *
 * @author  Farah Lariani
 */
class DriveRecordingService : Service() {

    /**
     * Runs the loop that refreshes the notification's distance.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /**
     * The running refresh loop, so a repeated start doesn't create a second one.
     */
    private var updates: Job? = null

    companion object {
        private const val CHANNEL_ID = "drive_recording_live"
        private const val NOTIFICATION_ID = 1

        /**
         * The recording red, used for the progress bar and the status bar chip.
         */
        private const val RECORDING_RED = 0xFFD32F2F.toInt()

        /**
         * Extra that asks Android 16+ to show the notification as a Live Update (status bar chip).
         * Written out because it only exists on API 36, and the app supports older phones.
         */
        private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

        /**
         * Whether the service is running in the foreground with its notification showing.
         * The home screen waits for this before minimizing the app, because Android only
         * lets the service keep getting location if it got going while the app was open.
         */
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        /**
         * How often the distance in the notification is refreshed. The clock updates on its own.
         */
        private const val UPDATE_INTERVAL_MS = 5_000L

        /**
         * Starts the service. Called by [LocationTracker] when a drive starts.
         *
         * @param context   Any context in the app
         */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, DriveRecordingService::class.java)
                )
            } catch (e: Exception) {
                // Android refuses to start it if the app isn't in the foreground.
                // The drive still records while the app is open.
                Log.e("DriverKarma", "Could not start the drive recording service", e)
            }
        }

        /**
         * Stops the service and removes its notification. Called by [LocationTracker] when a drive ends.
         *
         * @param context   Any context in the app
         */
        fun stop(context: Context) {
            context.stopService(Intent(context, DriveRecordingService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val tracker = LocationTracker.getInstance(this)
        createChannel()

        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(tracker),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                } else {
                    0
                }
            )
        } catch (e: Exception) {
            Log.e("DriverKarma", "Could not show the drive recording notification", e)
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        _isRunning.value = true

        // The drive may have ended before the service got going
        if (!tracker.isDriving.value) {
            stopSelf()
            return START_NOT_STICKY
        }

        updates?.cancel()
        updates = scope.launch {
            while (isActive) {
                delay(UPDATE_INTERVAL_MS)

                if (!tracker.isDriving.value) {
                    stopSelf()
                    break
                }

                if (canPostNotifications()) {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildNotification(tracker))
                }
            }
        }

        // If Android kills the app the drive in memory is gone, so don't restart an empty one
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Creates the notification channel. Default importance so Android allows it as a
     * Live Update, but with no sound, so starting a drive stays quiet.
     */
    private fun createChannel() {
        val channel = NotificationChannelCompat.Builder(
            CHANNEL_ID,
            NotificationManagerCompat.IMPORTANCE_DEFAULT
        )
            .setName("Drive recording")
            .setDescription("Shows while a drive is being recorded")
            .setSound(null, null)
            .setVibrationEnabled(false)
            .build()

        NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    /**
     * Builds the ongoing notification: a running clock, the distance so far,
     * a red progress bar and an End drive button. On Android 16+ it also asks to be
     * shown as a Live Update, which puts the timer in a chip in the status bar.
     *
     * @param tracker   The tracker recording the drive
     * @return          The notification to show
     */
    private fun buildNotification(tracker: LocationTracker): Notification {
        val startedAt = tracker.driveStartedAt.value ?: System.currentTimeMillis()
        val distanceKm = tracker.getTotalDistanceMeters() / 1000f

        // Tapping the notification brings the app back
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // End drive goes through the same path as the "end driving" voice command,
        // so the drive is uploaded and scored exactly like the in-app button
        val endDrive = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java)
                .putExtra(VoiceActions.EXTRA_FEATURE, VoiceActions.END_DRIVING_FROM_NOTIFICATION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_drive_recording)
            .setContentTitle("Recording your drive")
            .setContentText("%.1f km so far".format(distanceKm))
            .setWhen(startedAt)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setColor(RECORDING_RED)
            .setContentIntent(openApp)
            .addAction(0, "End drive", endDrive)
            .build()

        if (Build.VERSION.SDK_INT < 36) {
            return notification
        }

        // Android 16+: add a red progress bar that keeps moving, and ask for a Live Update.
        // The progress bar is indeterminate because a drive has no fixed length.
        return Notification.Builder.recoverBuilder(this, notification)
            .setStyle(
                Notification.ProgressStyle()
                    .setProgressIndeterminate(true)
                    .setProgressSegments(
                        listOf(Notification.ProgressStyle.Segment(1).setColor(RECORDING_RED))
                    )
            )
            .addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
            .build()
    }

    /**
     * Android 13+ only shows notifications once the user allows them.
     */
    private fun canPostNotifications(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}
