package com.tachibanayu24.monkzone.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import timber.log.Timber
import java.util.Locale

class SpeechRecognitionManager(
    private val context: Context,
    private val onResult: (String) -> Unit,
    private val onListeningStateChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Timber.d("Ready for speech")
            isListening = true
            onListeningStateChanged(true)
        }

        override fun onBeginningOfSpeech() {
            Timber.d("Beginning of speech")
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Audio level changed
        }

        override fun onBufferReceived(buffer: ByteArray?) {
            // Buffer received
        }

        override fun onEndOfSpeech() {
            Timber.d("End of speech")
            isListening = false
            onListeningStateChanged(false)
        }

        override fun onError(error: Int) {
            isListening = false
            onListeningStateChanged(false)
            val errorMessage = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                SpeechRecognizer.ERROR_CLIENT -> "Client side error"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
                SpeechRecognizer.ERROR_NETWORK -> "Network error"
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognition service busy"
                SpeechRecognizer.ERROR_SERVER -> "Server error"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input"
                else -> "Unknown error: $error"
            }
            Timber.e("Speech recognition error: $errorMessage")
            onError(errorMessage)
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            onListeningStateChanged(false)

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (!matches.isNullOrEmpty()) {
                val recognizedText = matches[0]
                Timber.d("Recognized: $recognizedText")
                onResult(recognizedText)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (!matches.isNullOrEmpty()) {
                Timber.d("Partial: ${matches[0]}")
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {
            Timber.d("Event: $eventType")
        }
    }

    fun initialize(): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Timber.e("Speech recognition not available")
            return false
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer?.setRecognitionListener(recognitionListener)
        Timber.d("Speech recognition initialized")
        return true
    }

    fun startListening() {
        if (isListening) {
            Timber.d("Already listening")
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.JAPANESE.toString())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }

        try {
            speechRecognizer?.startListening(intent)
            Timber.d("Started listening")
        } catch (e: Exception) {
            Timber.e(e, "Failed to start listening")
            onError("Failed to start speech recognition")
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            isListening = false
            onListeningStateChanged(false)
        } catch (e: Exception) {
            Timber.e(e, "Failed to stop listening")
        }
    }

    fun destroy() {
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
            isListening = false
        } catch (e: Exception) {
            Timber.e(e, "Failed to destroy speech recognizer")
        }
    }

    fun isListening(): Boolean = isListening

    companion object {
        fun checkPhraseMatch(recognizedText: String, targetPhrase: String): Boolean {
            val normalizedRecognized = normalizeText(recognizedText)
            val normalizedTarget = normalizeText(targetPhrase)

            // Check if the recognized text contains the target phrase
            return normalizedRecognized.contains(normalizedTarget)
        }

        private fun normalizeText(text: String): String {
            return text.lowercase()
                .replace(" ", "")
                .replace("　", "") // Full-width space
                .trim()
        }
    }
}
