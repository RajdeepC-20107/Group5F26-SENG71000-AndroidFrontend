package com.example.driverkarma.classes

import android.content.Context
import com.example.driverkarma.data.UserSession
import com.example.driverkarma.network.drive.DriveRepository
import com.example.driverkarma.network.drive.DriveUploadResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Ends the current drive and uploads it. Used by the End Driving button and by
 * automatic stop detection, so a drive is saved the same way however it ends.
 *
 * @author  Farah Lariani
 */
object DriveFinisher {

    /**
     * Drives shorter than this aren't scored.
     */
    const val MIN_DISTANCE_METERS = 150f

    /**
     * How ending a drive went.
     */
    sealed interface Result {
        /** There was no drive running, e.g. it was already ended another way. */
        data object NotDriving : Result

        /** The drive was too short to score. */
        data object NoDistance : Result

        /** Nobody is signed in, so the drive couldn't be uploaded. */
        data object NotSignedIn : Result

        /** The upload failed. The GPX file is still on the phone. */
        data object UploadFailed : Result

        /** The drive was uploaded and scored. */
        data class Saved(val response: DriveUploadResponse) : Result
    }

    /**
     * The latest drive that was saved, so the home screen can update its score
     * even when the drive was ended while the app was in the background.
     */
    private val _lastSaved = MutableStateFlow<DriveUploadResponse?>(null)
    val lastSaved: StateFlow<DriveUploadResponse?> = _lastSaved.asStateFlow()

    /**
     * Used when a drive ends in the background. Not tied to a screen or to the
     * recording service, so the upload isn't cancelled when the service stops.
     */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /**
     * Stops tracking, writes the GPX file and uploads the drive.
     *
     * @param context   Any context in the app
     * @param trimEnd   True when the drive ended by itself, to cut off the time parked or
     *                  walking away after the last moment at driving speed
     * @return          How it went
     */
    suspend fun finish(context: Context, trimEnd: Boolean = false): Result {
        val tracker = LocationTracker.getInstance(context)

        if (!tracker.isDriving.value) {
            return Result.NotDriving
        }

        tracker.stopTracking()

        val points = if (trimEnd) {
            AutoDriveDetector.trimToLastDriving(tracker.getLocations())
        } else {
            tracker.getLocations()
        }

        val distanceMeters = tracker.getTotalDistanceMeters(points)
        if (distanceMeters < MIN_DISTANCE_METERS) {
            return Result.NoDistance
        }

        val gpxFile = GpxFileManager().createGpxFile(context, points)

        // If Android restarted the app in the background the session may not be loaded yet
        if (UserSession.userId == null) {
            UserSession.restore(context)
        }
        val userId = UserSession.userId ?: return Result.NotSignedIn

        val response = DriveRepository().uploadDrive(userId, gpxFile, distanceMeters)
            ?: return Result.UploadFailed

        UserSession.profileScore = response.profileScore ?: UserSession.profileScore
        UserSession.save(context)
        _lastSaved.value = response

        return Result.Saved(response)
    }

    /**
     * Ends the drive without a screen open, then shows a notification with the result.
     *
     * @param context   Any context in the app
     * @param reason    Why the drive ended, shown in the notification
     */
    fun finishInBackground(context: Context, reason: String) {
        val appContext = context.applicationContext

        backgroundScope.launch {
            val result = finish(appContext, trimEnd = true)
            AutoDriveDetector.notifyDriveEnded(appContext, reason, result)
        }
    }
}
