package com.example.driverkarma.classes

/**
 * Commands sent to MainActivity by the app's own notifications, to start or end a
 * drive through the home screen. (These used to share a path with Google Assistant
 * voice commands, which were removed because Gemini doesn't support App Actions.)
 */
object DriveActions {
    /** The intent extra the command is sent in. */
    const val EXTRA_FEATURE = "feature"

    /** Sent by the End drive button on the recording notification. */
    const val END_DRIVING_FROM_NOTIFICATION = "END_DRIVING_FROM_NOTIFICATION"

    /** Sent by the "Looks like you're driving" notification. */
    const val START_DRIVING_FROM_DETECTION = "START_DRIVING_FROM_DETECTION"
}
