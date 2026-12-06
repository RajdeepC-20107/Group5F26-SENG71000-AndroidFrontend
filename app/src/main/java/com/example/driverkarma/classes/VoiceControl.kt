package com.example.driverkarma.classes

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Push-to-talk voice commands: the driver taps the mic button, the app listens once,
 * and "start driving" or "stop" starts or ends the drive. Uses Android's own speech
 * recognition.
 *
 * It listens once per tap instead of all the time, because Android's recognizer plays
 * a sound every time it starts listening, and always-on listening meant constant beeping.
 *
 * @param context       Any context in the app
 * @param onCommand     Called when a command is heard
 * @param onNotUnderstood   Called when the listen ends without a command
 *
 * @author  Farah Lariani
 */
class VoiceCommandListener(
    context: Context,
    private val onCommand: (VoiceCommand) -> Unit,
    private val onNotUnderstood: () -> Unit
) {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null

    /**
     * Partial and final results often both contain the command, so only act once per listen.
     */
    private var heardCommand = false

    /**
     * Whether it's listening right now, for the mic button's colour.
     */
    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    companion object {
        /**
         * Whether the microphone permission has been granted.
         *
         * @param context   Any context in the app
         */
        fun hasMicPermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Listens for one command.
     *
     * @return  False if it couldn't listen (no microphone permission or no speech recognition)
     */
    fun listenOnce(): Boolean {
        if (_listening.value) {
            return true
        }
        if (!hasMicPermission(appContext)) {
            return false
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            Log.w("DriverKarma", "Voice: this phone has no speech recognition")
            return false
        }

        val current = recognizer ?: SpeechRecognizer.createSpeechRecognizer(appContext).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)

        heardCommand = false
        _listening.value = true
        current.startListening(intent)
        return true
    }

    /**
     * Stops listening and frees the microphone, e.g. when the screen goes away.
     */
    fun release() {
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        _listening.value = false
    }

    /**
     * Checks everything the recognizer thinks it heard for a command.
     */
    private fun check(results: Bundle?) {
        if (heardCommand) {
            return
        }
        val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
        val command = heard.firstNotNullOfOrNull { VoiceCommands.parse(it) } ?: return

        Log.d("DriverKarma", "Voice: heard \"${heard.first()}\" -> $command")
        heardCommand = true
        onCommand(command)
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResults(partialResults: Bundle?) {
            // Reacts mid-sentence instead of waiting for the pause
            check(partialResults)
        }

        override fun onResults(results: Bundle?) {
            check(results)
            _listening.value = false
            if (!heardCommand) {
                onNotUnderstood()
            }
        }

        override fun onError(error: Int) {
            _listening.value = false
            if (!heardCommand) {
                onNotUnderstood()
            }
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
