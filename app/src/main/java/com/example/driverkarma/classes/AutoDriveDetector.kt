package com.example.driverkarma.classes

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.driverkarma.MainActivity
import com.example.driverkarma.R
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Starts and ends drives automatically when "Auto-detect drives" is on.
 *
 * Starting: while auto-detect is on, [DriveRecordingService] keeps running in the background
 * and watches GPS speed, even with the app minimized. A few fast readings in a row start a
 * drive. Being in a vehicle alone isn't enough, since that also happens on a bus or as a
 * passenger, so speed always has to agree. After a drive ends, a new one can only be
 * detected once the phone has been seen stopped. If the watching service isn't running
 * (e.g. after the phone restarts) and the phone reports getting into a vehicle, a
 * notification asks the driver to tap to start, since Android doesn't allow starting GPS
 * from the background.
 *
 * Ending: the drive ends and uploads after being stopped for [STOPPED_LIMIT_MS], or when
 * the phone reports leaving the vehicle. This works in the background.
 *
 * The speed checks can be tested in the emulator with a GPX route. The vehicle
 * updates only come from a real phone.
 *
 * @author  Farah Lariani
 */
object AutoDriveDetector {

    private const val PREF_NAME = "driver_karma_auto_detect"
    private const val KEY_ENABLED = "enabled"

    /**
     * Speed needed to start a drive. Lower when the phone already says it's in a vehicle.
     * 25 km/h is above most cycling and all running.
     */
    private const val START_SPEED_KMH = 25f
    private const val START_SPEED_IN_VEHICLE_KMH = 15f

    /**
     * How many fast readings in a row start a drive. With readings every
     * [WATCH_INTERVAL_MS] that's about 10 seconds of driving.
     */
    private const val FAST_READINGS_TO_START = 3
    private const val WATCH_INTERVAL_MS = 3_000L

    /**
     * Readings less accurate than this are skipped. GPS wobbles a lot when it's unsure,
     * and that wobble can look like movement.
     */
    private const val MAX_ACCURACY_M = 25f

    /**
     * The fast readings also have to carry the phone at least this far overall.
     * A parked phone's GPS bounces back and forth, so it never gets far from where it started.
     */
    private const val MIN_STREAK_DISTANCE_M = 50f

    /**
     * Below this speed the phone isn't counted as driving: parked, crawling, or the driver
     * walking away from the car (walking and slow jogging are under 10 km/h). Stop-and-go
     * traffic still goes over it now and then, so it doesn't end a drive.
     */
    private const val NOT_DRIVING_SPEED_KMH = 10f

    /**
     * How long the car has to be stopped before the drive ends by itself: 100 seconds.
     * Long enough for a red light or a drive-through queue, short enough that the drive
     * ends soon after parking.
     */
    const val STOPPED_LIMIT_MS = 100_000L

    /**
     * How far back to look when checking whether the phone really moved during a drive.
     */
    private const val BASELINE_MS = 5_000L

    /**
     * After a drive ends while still moving, detection comes back after this long even
     * without a stop, in case the driver ended it by mistake and kept driving.
     */
    private const val REDETECT_AFTER_MS = 60_000L

    private const val CHANNEL_ID = "drive_detection"
    private const val DETECTED_NOTIFICATION_ID = 2
    private const val ENDED_NOTIFICATION_ID = 3

    /**
     * Whether "Auto-detect drives" is switched on. Saved between launches.
     */
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /**
     * Whether the phone last reported being in a vehicle.
     */
    @Volatile
    private var inVehicle = false

    /**
     * Fires when the speed check decides a drive has started. The home screen listens
     * and starts the drive, since it handles permissions and minimizing the app.
     */
    private val _startRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val startRequests: SharedFlow<Unit> = _startRequests.asSharedFlow()

    /**
     * The location updates used for watching, or null when not watching.
     */
    private var watchCallback: LocationCallback? = null

    /**
     * Fast readings in a row so far.
     */
    private var fastReadings = 0

    /**
     * The previous watched point, for working out speed when GPS doesn't report it.
     */
    private var lastWatched: Location? = null

    /**
     * Where the current run of fast readings began.
     */
    private var streakStart: Location? = null

    /**
     * True right after a drive ends, until the phone is seen stopped or [REDETECT_AFTER_MS]
     * has passed. Without it, pressing End while still moving would start a new drive a
     * few seconds later.
     */
    private var waitingForStop = false

    /**
     * When the last drive ended, for [REDETECT_AFTER_MS].
     */
    private var driveEndedAt = 0L

    /**
     * Loads the saved setting.
     *
     * @param context   Any context in the app
     */
    fun load(context: Context) {
        _enabled.value = prefs(context).getBoolean(KEY_ENABLED, false)
    }

    /**
     * Turns auto-detection on or off and saves the choice.
     *
     * @param context   Any context in the app
     * @param on        Whether it should be on
     */
    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
        _enabled.value = on
        waitingForStop = false

        if (on) {
            registerVehicleUpdates(context)
        } else {
            stopWatching(context)
            unregisterVehicleUpdates(context)
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    /**
     * Starts watching GPS speed for a drive. Called while the home screen is open.
     *
     * @param context   Any context in the app
     */
    @SuppressLint("MissingPermission")
    fun startWatching(context: Context) {
        if (watchCallback != null || !hasLocationPermission(context)) {
            return
        }

        val appContext = context.applicationContext
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, WATCH_INTERVAL_MS)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    onWatchedLocation(appContext, location)
                }
            }
        }

        fastReadings = 0
        lastWatched = null
        streakStart = null
        watchCallback = callback

        LocationServices.getFusedLocationProviderClient(appContext)
            .requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    /**
     * Stops watching GPS speed, e.g. when the app leaves the screen or a drive starts.
     *
     * @param context   Any context in the app
     */
    fun stopWatching(context: Context) {
        watchCallback?.let {
            LocationServices.getFusedLocationProviderClient(context.applicationContext)
                .removeLocationUpdates(it)
        }
        watchCallback = null
        fastReadings = 0
        lastWatched = null
        streakStart = null
    }

    /**
     * Counts fast readings in a row and asks for a drive to start once there are enough.
     * Visible to the tests so they can feed in GPS points.
     */
    @VisibleForTesting
    internal fun onWatchedLocation(context: Context, location: Location) {
        if (LocationTracker.getInstance(context).isDriving.value) {
            fastReadings = 0
            streakStart = null
            return
        }

        if (location.hasAccuracy() && location.accuracy > MAX_ACCURACY_M) {
            Log.d("DriverKarma", "Auto-detect: skipped a reading, accuracy %.0f m".format(location.accuracy))
            return
        }

        val previous = lastWatched
        val speedKmh = speedKmh(previous, location)
        lastWatched = location

        if (waitingForStop) {
            if (previous != null && speedKmh < NOT_DRIVING_SPEED_KMH) {
                waitingForStop = false
                Log.d("DriverKarma", "Auto-detect: stopped, ready for the next drive")
            } else if (location.time - driveEndedAt >= REDETECT_AFTER_MS) {
                waitingForStop = false
                Log.d("DriverKarma", "Auto-detect: still driving a minute after the drive ended, ready again")
            }
            return
        }

        val needed = if (inVehicle) START_SPEED_IN_VEHICLE_KMH else START_SPEED_KMH

        if (speedKmh >= needed) {
            if (fastReadings == 0) {
                streakStart = previous
            }
            fastReadings++
        } else {
            fastReadings = 0
            streakStart = null
        }

        Log.d(
            "DriverKarma",
            "Auto-detect: %.1f km/h (needs %.0f), %d fast in a row".format(speedKmh, needed, fastReadings)
        )

        if (fastReadings >= FAST_READINGS_TO_START) {
            val travelled = streakStart?.distanceTo(location) ?: 0f
            fastReadings = 0
            streakStart = null

            if (travelled >= MIN_STREAK_DISTANCE_M) {
                _startRequests.tryEmit(Unit)
            } else {
                Log.d("DriverKarma", "Auto-detect: ignored, only moved %.0f m overall".format(travelled))
            }
        }
    }

    /**
     * Called when a drive ends. The next drive can only be detected once the phone is seen
     * stopped, or after a minute of driving on.
     */
    fun onDriveEnded() {
        waitingForStop = true
        driveEndedAt = System.currentTimeMillis()
        fastReadings = 0
        streakStart = null
    }

    /**
     * Whether the drive should end because the phone hasn't been at driving speed for
     * [STOPPED_LIMIT_MS], e.g. the car is parked or the driver has walked away from it.
     * Checked by [DriveRecordingService] while a drive is recording.
     *
     * @param tracker   The tracker recording the drive
     * @return          True once the car has been stopped long enough
     */
    fun shouldAutoStop(tracker: LocationTracker): Boolean {
        val startedAt = tracker.driveStartedAt.value ?: return false
        val points = tracker.getLocations()
        val now = System.currentTimeMillis()

        val lastDriving = lastDrivingIndex(points)?.let { maxOf(startedAt, points[it].time) } ?: startedAt
        Log.d(
            "DriverKarma",
            "Auto-stop: %d s since driving speed (ends at %d s)".format(
                (now - lastDriving) / 1000,
                STOPPED_LIMIT_MS / 1000
            )
        )

        return shouldAutoStop(startedAt, points, now)
    }

    /**
     * The auto-stop rule on its own, so the tests can check it with made-up points and times.
     *
     * @param startedAt When the drive started, in milliseconds since 1970
     * @param points    The drive's GPS points so far
     * @param now       The current time, in milliseconds since 1970
     * @return          True once the car has been stopped long enough
     */
    @VisibleForTesting
    internal fun shouldAutoStop(startedAt: Long, points: List<Location>, now: Long): Boolean {
        // Give the driver time to get going
        if (now - startedAt < STOPPED_LIMIT_MS) {
            return false
        }

        // When the phone was last at driving speed. If GPS stops sending points it also counts.
        val lastDriving = lastDrivingIndex(points)?.let { maxOf(startedAt, points[it].time) } ?: startedAt

        return now - lastDriving >= STOPPED_LIMIT_MS
    }

    /**
     * Cuts off the end of a drive that ended by itself: the minutes parked, or walking
     * away from the car, after the last moment at driving speed. Keeps the saved distance
     * and duration to the drive itself.
     *
     * @param points    The drive's GPS points
     * @return          The points up to the last one at driving speed, or all of them if
     *                  none were (so a slow drive is still saved as it was)
     */
    fun trimToLastDriving(points: List<Location>): List<Location> {
        val last = lastDrivingIndex(points) ?: return points
        return points.subList(0, last + 1)
    }

    /**
     * The index of the last point at driving speed, or null if there isn't one.
     */
    private fun lastDrivingIndex(points: List<Location>): Int? {
        for (i in points.indices.reversed()) {
            if (speedKmh(baselineFor(points, i), points[i]) >= NOT_DRIVING_SPEED_KMH) {
                return i
            }
        }
        return null
    }

    /**
     * The point to measure movement from: the latest one at least [BASELINE_MS] earlier.
     * During a drive GPS sends a point every second, and one second of slow driving can be
     * smaller than the GPS uncertainty, so a few seconds gives a fairer measure.
     */
    private fun baselineFor(points: List<Location>, index: Int): Location? {
        if (index == 0) {
            return null
        }
        val cutoff = points[index].time - BASELINE_MS
        for (j in index - 1 downTo 0) {
            if (points[j].time <= cutoff) {
                return points[j]
            }
        }
        return points[0]
    }

    /**
     * The speed at a point in km/h. Uses the speed GPS reports, or works it out from
     * the distance and time since the previous point when GPS doesn't report one
     * (the emulator's route playback, for example). Movement smaller than the GPS's
     * own uncertainty counts as no movement, since it's just wobble, and then any speed
     * GPS reports is ignored too: it can be stale, like the emulator repeating a route's
     * last speed after the route has finished.
     *
     * @param previous  The point before, or null for the first point
     * @param current   The point to get the speed for
     * @return          The speed in km/h
     */
    private fun speedKmh(previous: Location?, current: Location): Float {
        val reportedKmh = if (current.hasSpeed() && current.speed > 0f) current.speed * 3.6f else null

        // Nothing to compare with, so the reported speed is all there is
        if (previous == null) {
            return reportedKmh ?: 0f
        }

        val seconds = (current.time - previous.time) / 1000f
        if (seconds <= 0f) {
            return 0f
        }

        val distance = previous.distanceTo(current)
        val uncertainty = maxOf(
            if (previous.hasAccuracy()) previous.accuracy else 0f,
            if (current.hasAccuracy()) current.accuracy else 0f
        )
        // Didn't really move, whatever speed GPS reports
        if (distance <= uncertainty) {
            return 0f
        }

        return reportedKmh ?: (distance / seconds * 3.6f)
    }

    /**
     * Asks Google Play to tell [VehicleTransitionReceiver] when the phone gets into or out
     * of a vehicle. Does nothing without the physical activity permission.
     *
     * @param context   Any context in the app
     * @return          Google Play's answer, which the tests wait on, or null without permission
     */
    @SuppressLint("MissingPermission")
    fun registerVehicleUpdates(context: Context): Task<Void>? {
        if (!hasActivityPermission(context)) {
            return null
        }

        val transitions = listOf(
            ActivityTransition.ACTIVITY_TRANSITION_ENTER,
            ActivityTransition.ACTIVITY_TRANSITION_EXIT
        ).map { type ->
            ActivityTransition.Builder()
                .setActivityType(DetectedActivity.IN_VEHICLE)
                .setActivityTransition(type)
                .build()
        }

        return ActivityRecognition.getClient(context.applicationContext)
            .requestActivityTransitionUpdates(
                ActivityTransitionRequest(transitions),
                vehiclePendingIntent(context)
            )
            .addOnFailureListener {
                Log.e("DriverKarma", "Could not register for vehicle updates", it)
            }
    }

    /**
     * Stops the vehicle updates.
     *
     * @param context   Any context in the app
     */
    @SuppressLint("MissingPermission")
    fun unregisterVehicleUpdates(context: Context) {
        inVehicle = false

        if (!hasActivityPermission(context)) {
            return
        }

        ActivityRecognition.getClient(context.applicationContext)
            .removeActivityTransitionUpdates(vehiclePendingIntent(context))
    }

    /**
     * The intent Google Play sends vehicle updates to. Has to be mutable so Play can add the result.
     */
    private fun vehiclePendingIntent(context: Context): PendingIntent {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        return PendingIntent.getBroadcast(
            context.applicationContext,
            0,
            Intent(context.applicationContext, VehicleTransitionReceiver::class.java),
            flags
        )
    }

    /**
     * Handles the phone getting into or out of a vehicle.
     *
     * @param context   Any context in the app
     * @param entered   True for getting in, false for getting out
     */
    fun onVehicleTransition(context: Context, entered: Boolean) {
        inVehicle = entered
        val isDriving = LocationTracker.getInstance(context).isDriving.value

        if (entered && !isDriving && watchCallback == null) {
            // The app isn't on screen, so ask instead of starting GPS from the background
            notifyDriveDetected(context)
        } else if (!entered && isDriving) {
            DriveFinisher.finishInBackground(context, "You left the vehicle")
        }
    }

    /**
     * Whether the app may ask Google Play about physical activity.
     * Android 10+ asks the user. Older versions only need it in the manifest.
     *
     * @param context   Any context in the app
     */
    fun hasActivityPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Shows "Looks like you're driving". Tapping it opens the app and starts the drive.
     *
     * @param context   Any context in the app
     */
    private fun notifyDriveDetected(context: Context) {
        val startDrive = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(VoiceActions.EXTRA_FEATURE, VoiceActions.START_DRIVING_FROM_DETECTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_drive_recording)
            .setContentTitle("Looks like you're driving")
            .setContentText("Tap to start recording this drive.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(startDrive)
            .addAction(0, "Start recording", startDrive)
            .build()

        post(context, DETECTED_NOTIFICATION_ID, notification)
    }

    /**
     * Shows how a drive that ended by itself went.
     *
     * @param context   Any context in the app
     * @param reason    Why the drive ended
     * @param result    How saving the drive went
     */
    fun notifyDriveEnded(context: Context, reason: String, result: DriveFinisher.Result) {
        val outcome = when (result) {
            is DriveFinisher.Result.Saved -> "Drive saved. Your score is ${result.response.score}."
            DriveFinisher.Result.NoDistance -> "No distance travelled, so no score was generated."
            DriveFinisher.Result.NotSignedIn -> "Sign in again to save this drive."
            DriveFinisher.Result.UploadFailed -> "Couldn't upload the drive. It's still saved on your phone."
            DriveFinisher.Result.NotDriving -> return
        }

        val openApp = PendingIntent.getActivity(
            context,
            3,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_drive_recording)
            .setContentTitle("Drive ended: $reason")
            .setContentText(outcome)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()

        post(context, ENDED_NOTIFICATION_ID, notification)
    }

    /**
     * Posts a notification on the detection channel, if notifications are allowed.
     */
    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName("Drive detection")
                .setDescription("Tells you when a drive is detected or ends by itself")
                .build()
        )

        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

        if (allowed) {
            context.getSystemService(NotificationManager::class.java).notify(id, notification)
        }
    }
}
