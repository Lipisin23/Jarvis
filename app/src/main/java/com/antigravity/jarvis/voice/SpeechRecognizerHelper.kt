package com.antigravity.jarvis.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.antigravity.jarvis.utils.NetworkStatusProvider

class SpeechRecognizerHelper(private val context: Context) {

    enum class RecognitionMode {
        KEYWORD,
        COMMAND
    }

    interface Listener {
        fun onReadyForSpeech()
        fun onSpeechStarted() {}
        fun onRmsChanged(rmsdB: Float)
        fun onPartialResults(partialText: String)
        fun onFinalResult(recognizedText: String)
        fun onError(errorCode: Int, errorMessage: String)
    }

    private val TAG = "SpeechRecognizerHelper"
    private var speechRecognizer: SpeechRecognizer? = null
    private var listener: Listener? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val networkStatusProvider = NetworkStatusProvider(context)

    private var isListening = false
    private var isBeginningSpeech = false
    private var isSessionActive = false
    private var isRecognizerReady = false
    private var timeoutRunnable: Runnable? = null
    private var sessionGeneration = 0L
    private var recognitionMode = RecognitionMode.COMMAND
    private val streamsMutedByHelper = mutableSetOf<Int>()

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun isRecognitionAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        mode: RecognitionMode = RecognitionMode.COMMAND,
        biasingStrings: List<String> = emptyList()
    ) {
        mainHandler.post {
            if (!isRecognitionAvailable()) {
                listener?.onError(-1, "Служба распознавания речи недоступна")
                return@post
            }

            val generation = ++sessionGeneration
            cleanDestroyRecognizer()

            try {
                // Completely mute system streams so Google's ding is silent
                muteSystemBeep()

                val preferOffline = !networkStatusProvider.isOnline()
                speechRecognizer = createRecognizer(preferOffline).apply {
                    setRecognitionListener(createRecognitionListener(generation))
                }

                recognitionMode = mode

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && biasingStrings.isNotEmpty()) {
                        putStringArrayListExtra(
                            RecognizerIntent.EXTRA_BIASING_STRINGS,
                            ArrayList(biasingStrings.distinct())
                        )
                    }
                    val minimumLength = if (mode == RecognitionMode.KEYWORD) 1_000L else 4_000L
                    val completeSilence = if (mode == RecognitionMode.KEYWORD) 1_800L else 5_000L
                    val possibleSilence = if (mode == RecognitionMode.KEYWORD) 1_200L else 3_500L
                    putExtra("android.speech.extras.SPEECH_INPUT_MINIMUM_LENGTH_MILLIS", minimumLength)
                    putExtra("android.speech.extras.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", completeSilence)
                    putExtra("android.speech.extras.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS", possibleSilence)
                }

                isListening = true
                isBeginningSpeech = false
                isSessionActive = true
                isRecognizerReady = false
                speechRecognizer?.startListening(intent)

                // This is an inactivity watchdog, not a total recording limit. It is refreshed while
                // speech/partial results keep arriving, so a long sentence is never cut at 15 seconds.
                // A recognizer that never becomes ready is considered stuck quickly. Once ready,
                // onReadyForSpeech replaces this with the normal no-speech window.
                refreshInactivityTimeout(generation, 6_000L)

            } catch (e: Exception) {
                Log.e(TAG, "Failed to start listening", e)
                restoreSystemBeep()
                isListening = false
                isSessionActive = false
                listener?.onError(-2, "Ошибка микрофона: ${e.message}")
            }
        }
    }

    private fun createRecognizer(preferOffline: Boolean): SpeechRecognizer {
        return if (
            preferOffline &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context.applicationContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        }
    }

    fun stopListening() {
        mainHandler.post {
            sessionGeneration++
            isListening = false
            isBeginningSpeech = false
            isSessionActive = false
            isRecognizerReady = false
            cancelSafetyTimeout()
            restoreSystemBeep()
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {}
            cleanDestroyRecognizer()
        }
    }

    private fun cleanDestroyRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    private fun cancelSafetyTimeout() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    private fun refreshInactivityTimeout(generation: Long, delayMs: Long = 10_000L) {
        cancelSafetyTimeout()
        timeoutRunnable = Runnable {
            if (isSessionActive && generation == sessionGeneration) {
                Log.w(TAG, "Speech inactivity timeout fired in $recognitionMode mode")
                val recognizerWasReady = isRecognizerReady
                isSessionActive = false
                isRecognizerReady = false
                try {
                    speechRecognizer?.cancel()
                } catch (_: Exception) {}
                cleanDestroyRecognizer()
                restoreSystemBeep()
                if (recognizerWasReady) {
                    listener?.onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, "Время ожидания речи истекло")
                } else {
                    listener?.onError(SpeechRecognizer.ERROR_CLIENT, "Служба распознавания не запустилась")
                }
            }
        }
        mainHandler.postDelayed(timeoutRunnable!!, delayMs)
    }

    private fun muteSystemBeep() {
        synchronized(streamsMutedByHelper) {
            for (stream in BEEP_STREAMS) {
                try {
                    if (!audioManager.isStreamMute(stream)) {
                        audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                        streamsMutedByHelper.add(stream)
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Unable to mute stream $stream", error)
                }
            }
        }
    }

    private fun restoreSystemBeep() {
        synchronized(streamsMutedByHelper) {
            val streamsToRestore = streamsMutedByHelper.toList()
            streamsMutedByHelper.clear()
            for (stream in streamsToRestore) {
                try {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                } catch (error: Exception) {
                    Log.w(TAG, "Unable to restore stream $stream", error)
                }
            }
        }
    }

    private fun createRecognitionListener(generation: Long): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (generation != sessionGeneration) return
                isRecognizerReady = true
                // Restore system volume after Google speech engine has finished start handshake
                mainHandler.postDelayed({
                    if (generation == sessionGeneration) restoreSystemBeep()
                }, 250L)
                refreshInactivityTimeout(
                    generation,
                    if (recognitionMode == RecognitionMode.KEYWORD) 12_000L else 20_000L
                )
                listener?.onReadyForSpeech()
            }

            override fun onBeginningOfSpeech() {
                if (generation != sessionGeneration) return
                isBeginningSpeech = true
                restoreSystemBeep()
                refreshInactivityTimeout(generation)
                listener?.onSpeechStarted()
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (generation != sessionGeneration) return
                if (isBeginningSpeech && rmsdB > -2f) {
                    refreshInactivityTimeout(generation)
                }
                listener?.onRmsChanged(rmsdB)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                if (generation != sessionGeneration) return
                isListening = false
                restoreSystemBeep()
                refreshInactivityTimeout(generation, 8_000L)
            }

            override fun onError(error: Int) {
                if (generation != sessionGeneration) return
                isListening = false
                isBeginningSpeech = false
                isSessionActive = false
                isRecognizerReady = false
                cancelSafetyTimeout()
                restoreSystemBeep()

                val errorMsg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Ошибка аудиоустройства"
                    SpeechRecognizer.ERROR_CLIENT -> "Клиентская ошибка"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Требуется разрешение на микрофон"
                    SpeechRecognizer.ERROR_NETWORK -> "Ошибка подключения к сети"
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Таймаут подключения"
                    SpeechRecognizer.ERROR_NO_MATCH -> "Речь не распознана"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Служба распознавания занята"
                    SpeechRecognizer.ERROR_SERVER -> "Ошибка сервера распознавания"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Время ожидания речи истекло"
                    else -> "Код ошибки: $error"
                }

                Log.w(TAG, "SpeechRecognizer error: $error ($errorMsg)")
                cleanDestroyRecognizer()
                listener?.onError(error, errorMsg)
            }

            override fun onResults(results: Bundle?) {
                if (generation != sessionGeneration) return
                isListening = false
                isBeginningSpeech = false
                isSessionActive = false
                isRecognizerReady = false
                cancelSafetyTimeout()
                restoreSystemBeep()

                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val finalResult = matches?.firstOrNull() ?: ""

                cleanDestroyRecognizer()
                listener?.onFinalResult(finalResult)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (generation != sessionGeneration) return
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull() ?: ""
                if (partial.isNotBlank()) {
                    refreshInactivityTimeout(generation)
                    listener?.onPartialResults(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    private companion object {
        val BEEP_STREAMS = intArrayOf(
            AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_SYSTEM
        )
    }
}
