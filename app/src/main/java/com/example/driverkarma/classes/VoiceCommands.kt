package com.example.driverkarma.classes

/**
 * What the driver asked for by voice.
 */
enum class VoiceCommand { START, STOP }

/**
 * Turns what speech recognition heard into a command. Kept separate from the
 * listening code so it can be tested on its own.
 *
 * Stopping is easy on purpose ("stop" on its own works), because a driver wants
 * that to just work. Starting needs a full phrase like "start driving", so talking
 * about starting something else doesn't start a drive.
 *
 * @author  Farah Lariani
 */
object VoiceCommands {

    private val STOP_PATTERNS = listOf(
        Regex("\\bstop\\b"),
        Regex("\\bend (the |my )?(drive|driving|trip|recording)\\b"),
        Regex("\\bfinish (the |my )?(drive|driving|trip)\\b")
    )

    private val START_PATTERNS = listOf(
        Regex("\\bstart (a |the |my )?(drive|driving|trip|recording)\\b"),
        Regex("\\bbegin (a |the |my )?(drive|driving|trip|recording)\\b")
    )

    /**
     * @param heard One of the things speech recognition thinks it heard
     * @return      The command, or null if it wasn't one
     */
    fun parse(heard: String): VoiceCommand? {
        val text = heard.lowercase()
        return when {
            STOP_PATTERNS.any { it.containsMatchIn(text) } -> VoiceCommand.STOP
            START_PATTERNS.any { it.containsMatchIn(text) } -> VoiceCommand.START
            else -> null
        }
    }
}
