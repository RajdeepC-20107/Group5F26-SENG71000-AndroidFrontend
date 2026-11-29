package com.example.driverkarma.classes

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult

/**
 * Class that receives the activity state of the phone to detect if it is in a vehicle
 */
class DrivingDetectionReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        if (!ActivityTransitionResult.hasResult(intent)) {
            return
        }

        val result =
            ActivityTransitionResult.extractResult(intent)
                ?: return

        for (event in result.transitionEvents) {
            when (event.transitionType) {

                ActivityTransition.ACTIVITY_TRANSITION_ENTER -> {
                    // Vehicle detected.
                }

                ActivityTransition.ACTIVITY_TRANSITION_EXIT -> {
                    // Vehicle exited.
                }
            }
        }
    }
}
