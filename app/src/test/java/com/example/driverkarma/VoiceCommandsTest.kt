package com.example.driverkarma

import com.example.driverkarma.classes.VoiceCommand
import com.example.driverkarma.classes.VoiceCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Checks which phrases count as voice commands. Runs on the computer, no emulator needed:
 * right-click this file and pick Run 'VoiceCommandsTest'.
 *
 * @author  Farah Lariani
 */
class VoiceCommandsTest {

    @Test
    fun startPhrases() {
        for (phrase in listOf("start driving", "Start a drive", "begin driving", "ok start the trip", "start recording")) {
            assertEquals(phrase, VoiceCommand.START, VoiceCommands.parse(phrase))
        }
    }

    @Test
    fun stopPhrases() {
        for (phrase in listOf("stop", "Stop driving", "end the drive", "end driving", "please stop", "finish my trip")) {
            assertEquals(phrase, VoiceCommand.STOP, VoiceCommands.parse(phrase))
        }
    }

    @Test
    fun everydayTalkIsIgnored() {
        for (phrase in listOf(
            "turn left at the start of the road",
            "I'll start dinner when we get home",
            "the weekend is ending",
            "drive safe",
            "stoplight ahead",
            ""
        )) {
            assertNull(phrase, VoiceCommands.parse(phrase))
        }
    }
}
