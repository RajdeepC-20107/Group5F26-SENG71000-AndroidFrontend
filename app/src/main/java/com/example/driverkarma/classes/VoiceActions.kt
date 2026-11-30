package com.example.driverkarma.classes

/**
 * Values shared between the App Action declaration and its handling code.
 */
object VoiceActions {
    /** Extra sent by Gemini / Google Assistant App Actions. */
    const val EXTRA_FEATURE = "feature"

    /** Matches the START_DRIVING shortcut ID in res/xml/shortcuts.xml. */
    const val START_DRIVING = "START_DRIVING"

    /** Matches the END_DRIVING shortcut ID in res/xml/shortcuts.xml. */
    const val END_DRIVING = "END_DRIVING"
}
