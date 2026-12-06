package com.example.driverkarma.classes

import android.Manifest
import android.content.Context
import android.location.Location
import android.os.Looper
import androidx.annotation.RequiresPermission
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Class that manages the starting, ending, and polling of location data.
 * @author  Rajdeep Chowdhury
 */
class LocationTracker private constructor(context: Context) {

    /**
     * Application context, so the tracker does not hold onto an Activity.
     */
    private val appContext = context.applicationContext

    /**
     * Fused Location Provider client
     */
    private val fusedLocationClient =
        LocationServices.getFusedLocationProviderClient(appContext)

    /**
     * List that stores the location data polled over time.
     */
    private val locations = mutableListOf<Location>()

    /**
     * Callback for Fused Location Provider client
     */
    private var locationCallback: LocationCallback? = null

    /**
     * Whether a driving session is currently being tracked.
     */
    private val _isDriving = MutableStateFlow(false)

    /**
     * The amount of GPS distance offset that is required to accept a
     * point in getTotalDistanceMeters().
     * It is made to cancel out GPS jitter noise.
     */
    private val REQUIRED_GPS_OFFSET:Float = 5f

    val isDriving: StateFlow<Boolean> = _isDriving.asStateFlow()

    /**
     * When the current drive started (milliseconds since 1970), or null when not driving.
     * Used for the running timer on the home screen and in the notification.
     */
    private val _driveStartedAt = MutableStateFlow<Long?>(null)
    val driveStartedAt: StateFlow<Long?> = _driveStartedAt.asStateFlow()

    companion object {
        @Volatile
        private var instance: LocationTracker? = null

        /**
         * Returns the single tracker shared by the UI, the notifications and auto-detect.
         */
        fun getInstance(context: Context): LocationTracker =
            instance ?: synchronized(this) {
                instance ?: LocationTracker(context.applicationContext).also {
                    instance = it
                }
            }
    }

    /**
     * Begins the polling of location data, so as long as the required permissions are granted.
     * Also starts [DriveRecordingService] so recording carries on when the app is minimized.
     *
     * @author  Rajdeep Chowdhury
     * @author  Farah Lariani
     */
    @RequiresPermission(
        allOf = [
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ]
    )
    fun startTracking() {
        if (_isDriving.value) {
            return
        }

        synchronized(locations) {
            locations.clear()
        }

        val locationRequest =
            LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY,
                1000L
            )
                .setMinUpdateIntervalMillis(500L)
                .build()

        locationCallback = object : LocationCallback() {

            override fun onLocationResult(
                locationResult: LocationResult
            ) {
                locationResult.locations.forEach { location ->

                    synchronized(locations) {
                        locations.add(Location(location))
                    }

                }
            }
        }

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback!!,
            Looper.getMainLooper()
        )

        _driveStartedAt.value = System.currentTimeMillis()
        _isDriving.value = true

        DriveRecordingService.start(appContext)
    }

    /**
     * Stops the tracking and polling of location data, and removes the recording notification.
     *
     * @author  Rajdeep Chowdhury
     * @author  Farah Lariani
     */
    fun stopTracking() {
        locationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
        }

        locationCallback = null
        _isDriving.value = false
        _driveStartedAt.value = null

        DriveRecordingService.stop(appContext)
    }

    /**
     * Returns the location points of the latest session.
     *
     * @author  Rajdeep Chowdhury
     */
    fun getLocations(): List<Location> {
        synchronized(locations) {
            return locations.toList()
        }
    }

    /**
     * Returns the total distance travelled during the latest session, in metres.
     * Consecutive points are added together with [Location.distanceTo], so a
     * stationary session with no real movement produces zero distance.
     *
     * @author  Rajdeep Chowdhury
     */
    fun getTotalDistanceMeters(): Float = getTotalDistanceMeters(getLocations())

    /**
     * The same distance, for a given list of points. Used when the end of a drive is
     * trimmed off after it ends by itself.
     *
     * @param points    The points to measure
     *
     * @author  Rajdeep Chowdhury
     * @author  Farah Lariani
     */
    fun getTotalDistanceMeters(points: List<Location>): Float {
        if (points.size < 2) return 0f

        var total = 0f
        var anchor = points[0]

        for (i in 1 until points.size) {
            val dist = anchor.distanceTo(points[i])
            if (dist > REQUIRED_GPS_OFFSET) {
                total += dist
                anchor = points[i]
            }
        }

        return total
    }
}
