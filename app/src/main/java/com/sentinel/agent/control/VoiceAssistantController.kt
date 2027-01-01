package com.sentinel.agent.control

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Provides ChatGPT-style push-to-talk Speech-to-Text (supporting Hindi, Hinglish, and English)
 * and Text-to-Speech read-aloud replies using native Android APIs with zero external SDK weight.
 */
class VoiceAssistantController(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(onFinalResult: (String) -> Unit) {
        mainHandler.post {
            _voiceError.value = null
            _partialText.value = ""

            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _voiceError.value = "Speech recognition unavailable on this device"
                return@post
            }

            stopSpeaking()
            destroyRecognizer()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
                speechRecognizer = it
            }

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _isListening.value = false
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    _partialText.value = ""
                    if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_CLIENT) {
                        _voiceError.value = speechErrorLabel(error)
                    }
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    _partialText.value = ""
                    if (text.isNotBlank()) {
                        onFinalResult(text)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    _partialText.value = partial
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                // en-IN recognizes English, Hinglish, and common Hindi commands smoothly on Indian devices.
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }

            runCatching {
                recognizer.startListening(intent)
                _isListening.value = true
            }.onFailure { err ->
                _isListening.value = false
                _voiceError.value = err.message ?: "Failed to start microphone"
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
            _isListening.value = false
        }
    }

    fun speak(messageId: String, rawText: String) {
        if (_speakingMessageId.value == messageId) {
            stopSpeaking()
            return
        }
        val cleanText = stripMarkdownForSpeech(rawText).take(1200)
        if (cleanText.isBlank()) return

        mainHandler.post {
            if (tts == null) {
                tts = TextToSpeech(context.applicationContext) { status ->
                    ttsReady = status == TextToSpeech.SUCCESS
                    if (ttsReady) {
                        val containsDevanagari = cleanText.any { it in '\u0900'..'\u097F' }
                        val locale = if (containsDevanagari) Locale("hi", "IN") else Locale("en", "IN")
                        val res = tts?.setLanguage(locale)
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts?.language = Locale.US
                        }
                        attachTtsListener()
                        speakInternal(messageId, cleanText)
                    }
                }
            } else if (ttsReady) {
                val containsDevanagari = cleanText.any { it in '\u0900'..'\u097F' }
                val locale = if (containsDevanagari) Locale("hi", "IN") else Locale("en", "IN")
                val res = tts?.setLanguage(locale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.US
                }
                speakInternal(messageId, cleanText)
            }
        }
    }

    private fun attachTtsListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _speakingMessageId.value = utteranceId
            }

            override fun onDone(utteranceId: String?) {
                if (_speakingMessageId.value == utteranceId) {
                    _speakingMessageId.value = null
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (_speakingMessageId.value == utteranceId) {
                    _speakingMessageId.value = null
                }
            }
        })
    }

    private fun speakInternal(messageId: String, text: String) {
        _speakingMessageId.value = messageId
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, messageId)
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { tts?.stop() }
            _speakingMessageId.value = null
        }
    }

    fun clearError() {
        _voiceError.value = null
    }

    fun release() {
        mainHandler.post {
            destroyRecognizer()
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
            ttsReady = false
            _speakingMessageId.value = null
            _isListening.value = false
        }
    }

    private fun destroyRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun speechErrorLabel(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow Microphone permission to use Voice"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone busy — try again"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
        else -> "Voice input error ($code)"
    }

    private fun stripMarkdownForSpeech(text: String): String =
        text
            .replace(Regex("""```[\s\S]*?```"""), " code snippet ")
            .replace(Regex("""`([^`]+)`"""), "$1")
            .replace(Regex("""[*_#>-]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}
