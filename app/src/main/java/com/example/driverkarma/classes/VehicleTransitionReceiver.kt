package com.example.driverkarma.classes

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

/**
 * Receives Google Play's activity updates when the phone gets into or out of a vehicle,
 * and passes them to [AutoDriveDetector]. Works while the app is closed.
 *
 * @author  Farah Lariani
 */
class VehicleTransitionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) {
            return
        }

        val result = ActivityTransitionResult.extractResult(intent) ?: return
        val appContext = context.applicationContext

        // The setting may not be loaded if the app was closed
        AutoDriveDetector.load(appContext)
        if (!AutoDriveDetector.enabled.value) {
            return
        }

        // Only the newest vehicle event matters
        val latest = result.transitionEvents.lastOrNull {
            it.activityType == DetectedActivity.IN_VEHICLE
        } ?: return

        AutoDriveDetector.onVehicleTransition(
            appContext,
            entered = latest.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER
        )
    }
}
