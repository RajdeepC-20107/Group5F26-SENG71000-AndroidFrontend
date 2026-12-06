package com.example.driverkarma

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.driverkarma.classes.AutoDriveDetector
import com.example.driverkarma.classes.LocationTracker
import com.example.driverkarma.classes.VehicleTransitionReceiver
import com.google.android.gms.common.internal.safeparcel.SafeParcelableSerializer
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionEvent
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Checks automatic drive detection on the emulator, without a real drive.
 *
 * The vehicle tests send the same broadcast Google Play sends when the phone gets into
 * or out of a vehicle, packed the same way, so the real receiver code handles it.
 * The speed tests feed in made-up GPS points.
 *
 * Run it in Android Studio: right-click this file and pick Run 'AutoDriveDetectorTest',
 * with the emulator running.
 *
 * @author  Farah Lariani
 */
@RunWith(AndroidJUnit4::class)
class AutoDriveDetectorTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val tracker = LocationTracker.getInstance(context)

    companion object {
        /** Where Google Play puts the result in its broadcast. */
        private const val TRANSITION_RESULT_EXTRA =
            "com.google.android.location.internal.EXTRA_ACTIVITY_TRANSITION_RESULT"

        private const val DETECTED_NOTIFICATION_ID = 2
        private const val ENDED_NOTIFICATION_ID = 3

        /** Roughly 0.0003 degrees of latitude is 33 metres. */
        private const val STEP_DEGREES = 0.0003

        /** Roughly 0.00036 degrees of latitude is 40 metres. */
        private const val WOBBLE_DEGREES = 0.00036
    }

    @Before
    fun setUp() {
        grant(Manifest.permission.ACCESS_FINE_LOCATION)
        grant(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            grant(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            grant(Manifest.permission.POST_NOTIFICATIONS)
        }

        notifications.cancelAll()
        instrumentation.runOnMainSync {
            if (tracker.isDriving.value) {
                tracker.stopTracking()
            }
            AutoDriveDetector.setEnabled(context, true)
        }
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync {
            if (tracker.isDriving.value) {
                tracker.stopTracking()
            }
            AutoDriveDetector.setEnabled(context, false)
        }
        notifications.cancelAll()
    }

    // ---------- Vehicle detection (the part that normally needs a real phone) ----------

    @Test
    fun googlePlayAcceptsTheVehicleRegistration() {
        val task = AutoDriveDetector.registerVehicleUpdates(context)
        assertNotNull("Physical activity permission should be granted", task)

        // Throws if Google Play refuses, e.g. the emulator image has no Play services
        Tasks.await(task!!, 10, TimeUnit.SECONDS)
    }

    @Test
    fun gettingIntoAVehicle_withNoDrive_showsLooksLikeYoureDriving() {
        sendVehicleTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)

        val notification = waitForNotification(DETECTED_NOTIFICATION_ID)
        assertNotNull("The 'Looks like you're driving' notification should appear", notification)
        assertEquals(
            "Looks like you're driving",
            notification!!.extras.getString(Notification.EXTRA_TITLE)
        )
        assertFalse("A drive must not start without the driver tapping", tracker.isDriving.value)
    }

    @Test
    fun leavingTheVehicle_duringADrive_endsTheDrive() {
        instrumentation.runOnMainSync { tracker.startTracking() }
        assertTrue(tracker.isDriving.value)

        sendVehicleTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT)

        val ended = waitUntil { !tracker.isDriving.value }
        assertTrue("The drive should end after leaving the vehicle", ended)

        // No real movement in the test, so it ends without a score, but it still reports why
        val notification = waitForNotification(ENDED_NOTIFICATION_ID)
        assertNotNull("The 'Drive ended' notification should appear", notification)
        assertEquals(
            "Drive ended: You left the vehicle",
            notification!!.extras.getString(Notification.EXTRA_TITLE)
        )
    }

    @Test
    fun vehicleUpdates_areIgnoredWhenAutoDetectIsOff() {
        instrumentation.runOnMainSync { AutoDriveDetector.setEnabled(context, false) }

        sendVehicleTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)

        assertNull(
            "No notification should appear with auto-detect off",
            waitForNotification(DETECTED_NOTIFICATION_ID, timeoutMs = 2_000)
        )
    }

    // ---------- Speed check for starting ----------

    @Test
    fun drivingSpeed_startsADrive() {
        // About 33 m every 3 s is 40 km/h. No GPS speed on the points, like the emulator's routes.
        assertTrue(feedPointsAndWaitForStart(seconds = 3, steps = 5))
    }

    @Test
    fun walkingSpeed_doesNotStartADrive() {
        // About 33 m every 30 s is 4 km/h
        assertFalse(feedPointsAndWaitForStart(seconds = 30, steps = 5))
    }

    @Test
    fun gpsWobbleWhileParked_doesNotStartADrive() {
        // 40 m back and forth every 3 s looks like 48 km/h, but the phone never goes anywhere
        assertFalse(feedPointsAndWaitForStart(seconds = 3, steps = 8, wobble = true, accuracy = 20f))
    }

    @Test
    fun inaccurateReadings_doNotStartADrive() {
        // Real movement, but every reading is too unsure (60 m) to trust
        assertFalse(feedPointsAndWaitForStart(seconds = 3, steps = 5, accuracy = 60f))
    }

    @Test
    fun afterADriveEnds_aNewOneNeedsAStopFirst() {
        val base = System.currentTimeMillis()
        val lat = 43.4643
        AutoDriveDetector.onDriveEnded()

        // Still moving right after the drive ended (e.g. End pressed while driving): no new drive
        val stillMoving = (0 until 5).map { point(lat + it * STEP_DEGREES, base + it * 3_000L) }
        assertFalse(feed(stillMoving))

        // Stops for a moment, then drives off again: that's a new drive
        val parkedAt = lat + 4 * STEP_DEGREES
        val stopThenDrive = listOf(
            point(parkedAt, base + 15_000L),
            point(parkedAt, base + 18_000L)
        ) + (1..5).map { point(parkedAt + it * STEP_DEGREES, base + 18_000L + it * 3_000L) }
        assertTrue(feed(stopThenDrive))
    }

    @Test
    fun endedWhileDriving_isDetectedAgainAfterAMinute() {
        // End pressed mid-drive, then the driver keeps going at 40 km/h for 75 seconds
        val base = System.currentTimeMillis()
        AutoDriveDetector.onDriveEnded()

        val keepsDriving = (0..25).map { point(43.4643 + it * STEP_DEGREES, base + it * 3_000L) }

        assertTrue(feed(keepsDriving))
    }

    @Test
    fun frozenRouteAfterADrive_stillAllowsTheNextDrive() {
        // After a drive ends, the emulator's frozen route repeats the same spot while still
        // reporting 50 km/h. That has to count as stopped, or no new drive is ever detected.
        val base = System.currentTimeMillis()
        val lat = 43.4643
        AutoDriveDetector.onDriveEnded()

        val frozen = (0 until 3).map { point(lat, base + it * 3_000L).apply { speed = 50f / 3.6f } }
        val nextDrive = (1..5).map { point(lat + it * STEP_DEGREES, base + 6_000L + it * 3_000L) }

        assertTrue(feed(frozen + nextDrive))
    }

    // ---------- Stopped for 100 seconds ----------

    @Test
    fun stoppedForFiveMinutes_endsTheDrive() {
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60_000
        // Moving for the first 5 minutes, then parked
        val points = movingThenParked(startedAt, movingUntil = now - 5 * 60_000, until = now)

        assertTrue(AutoDriveDetector.shouldAutoStop(startedAt, points, now))
    }

    @Test
    fun stoppedForOneMinute_keepsTheDriveGoing() {
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60_000
        // Moving until a minute ago, e.g. a red light
        val points = movingThenParked(startedAt, movingUntil = now - 60_000, until = now)

        assertFalse(AutoDriveDetector.shouldAutoStop(startedAt, points, now))
    }

    @Test
    fun walkingAwayFromTheCar_endsTheDrive() {
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60_000
        // Driving at 36 km/h, then getting out and walking briskly (6 km/h) for 5 minutes
        val points = driveThenAtSpeed(startedAt, drivingUntil = now - 5 * 60_000, until = now, thenKmh = 6.0)

        assertTrue(AutoDriveDetector.shouldAutoStop(startedAt, points, now))
    }

    @Test
    fun stopAndGoTraffic_keepsTheDriveGoing() {
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60_000
        // Mostly stopped, but moving at 20 km/h for 10 seconds every minute
        val points = mutableListOf<Location>()
        var lat = 43.4643
        var time = startedAt
        var i = 0
        while (time <= now) {
            if (i % 6 == 0) lat += kmhToDegreesPer10s(20.0)
            points += point(lat, time)
            time += 10_000
            i++
        }

        assertFalse(AutoDriveDetector.shouldAutoStop(startedAt, points, now))
    }

    @Test
    fun endedByItself_savesOnlyTheDrivingPart() {
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60_000
        val drivingUntil = now - 5 * 60_000
        val points = driveThenAtSpeed(startedAt, drivingUntil, until = now, thenKmh = 6.0)

        val trimmed = AutoDriveDetector.trimToLastDriving(points)

        assertTrue("The walking part should be cut off", trimmed.size < points.size)
        assertTrue("It should end where the driving ended", trimmed.last().time <= drivingUntil)
        assertTrue("It should keep the driving", trimmed.last().time >= drivingUntil - 10_000)
    }

    @Test
    fun frozenSpeedAfterTheRouteEnds_stillEndsTheDrive() {
        // Like the emulator after a route finishes: the location stops changing,
        // but every reading still reports the route's last speed (50 km/h)
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60_000
        val parkedFrom = now - 5 * 60_000
        val points = driveThenAtSpeed(startedAt, drivingUntil = parkedFrom, until = now, thenKmh = 0.0)
            .onEach { it.speed = 50f / 3.6f }

        assertTrue(AutoDriveDetector.shouldAutoStop(startedAt, points, now))
    }

    @Test
    fun slowCityDriving_withPointsEverySecond_keepsTheDriveGoing() {
        // 15 km/h with a point every second (4 m apart) and 5 m GPS uncertainty:
        // each step is smaller than the uncertainty, but it's still driving
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60_000
        val points = mutableListOf<Location>()
        var lat = 43.4643
        var time = startedAt
        while (time <= now) {
            lat += 15.0 / 3.6 / 111_000
            points += point(lat, time).apply { accuracy = 5f }
            time += 1_000
        }

        assertFalse(AutoDriveDetector.shouldAutoStop(startedAt, points, now))
    }

    @Test
    fun shortDrive_isNotEndedRightAway() {
        val now = System.currentTimeMillis()
        val startedAt = now - 60_000

        assertFalse(AutoDriveDetector.shouldAutoStop(startedAt, emptyList(), now))
    }

    // ---------- Helpers ----------

    private fun grant(permission: String) {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
    }

    /**
     * Sends the broadcast Google Play sends for a vehicle event, to the real receiver.
     */
    private fun sendVehicleTransition(transitionType: Int) {
        val event = ActivityTransitionEvent(
            DetectedActivity.IN_VEHICLE,
            transitionType,
            SystemClock.elapsedRealtimeNanos()
        )
        val intent = Intent(context, VehicleTransitionReceiver::class.java)
        SafeParcelableSerializer.serializeToIntentExtra(
            ActivityTransitionResult(listOf(event)),
            intent,
            TRANSITION_RESULT_EXTRA
        )

        // Proves the broadcast looks like Google Play's before sending it
        assertTrue(ActivityTransitionResult.hasResult(intent))

        context.sendBroadcast(intent)
    }

    private fun waitForNotification(id: Int, timeoutMs: Long = 10_000): Notification? {
        var found: Notification? = null
        waitUntil(timeoutMs) {
            found = notifications.activeNotifications.firstOrNull { it.id == id }?.notification
            found != null
        }
        return found
    }

    private fun waitUntil(timeoutMs: Long = 10_000, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (check()) return true
            Thread.sleep(200)
        }
        return check()
    }

    /**
     * Feeds points 33 m apart (or 40 m back and forth with [wobble]), [seconds] apart,
     * and reports whether a drive start was asked for.
     */
    private fun feedPointsAndWaitForStart(
        seconds: Int,
        steps: Int,
        wobble: Boolean = false,
        accuracy: Float? = null
    ): Boolean {
        val base = System.currentTimeMillis()
        val points = (0 until steps).map { i ->
            val latitude = if (wobble) {
                43.4643 + (i % 2) * WOBBLE_DEGREES
            } else {
                43.4643 + i * STEP_DEGREES
            }
            point(latitude, base + i * seconds * 1000L).apply {
                accuracy?.let { this.accuracy = it }
            }
        }
        return feed(points)
    }

    /**
     * Feeds the points to the speed check and reports whether a drive start was asked for.
     */
    private fun feed(points: List<Location>): Boolean = runBlocking {
        val started = async(Dispatchers.Default) {
            withTimeoutOrNull(3_000) { AutoDriveDetector.startRequests.first() } != null
        }
        delay(300) // let the listener subscribe

        instrumentation.runOnMainSync {
            for (reading in points) {
                AutoDriveDetector.onWatchedLocation(context, reading)
            }
        }

        started.await()
    }

    /**
     * A point every 10 seconds: moving 33 m each time until [movingUntil], then not moving.
     */
    private fun movingThenParked(startedAt: Long, movingUntil: Long, until: Long): List<Location> {
        val points = mutableListOf<Location>()
        var lat = 43.4643
        var time = startedAt
        while (time <= until) {
            if (time <= movingUntil) lat += STEP_DEGREES
            points += point(lat, time)
            time += 10_000
        }
        return points
    }

    /**
     * A point every 10 seconds: driving at 36 km/h until [drivingUntil], then at [thenKmh].
     */
    private fun driveThenAtSpeed(
        startedAt: Long,
        drivingUntil: Long,
        until: Long,
        thenKmh: Double
    ): List<Location> {
        val points = mutableListOf<Location>()
        var lat = 43.4643
        var time = startedAt
        while (time <= until) {
            lat += kmhToDegreesPer10s(if (time <= drivingUntil) 36.0 else thenKmh)
            points += point(lat, time)
            time += 10_000
        }
        return points
    }

    /** How many degrees of latitude are covered in 10 seconds at a speed (1 degree is about 111 km). */
    private fun kmhToDegreesPer10s(kmh: Double) = kmh / 3.6 * 10 / 111_000

    private fun point(latitude: Double, time: Long) = Location("test").apply {
        this.latitude = latitude
        this.longitude = -80.5204
        this.time = time
    }
}
