package com.antigravity.jarvis.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.antigravity.jarvis.data.AppPreferences
import com.antigravity.jarvis.utils.TextFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class TextToSpeechHelper(
    private val context: Context,
    private val preferences: AppPreferences
) : TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "TextToSpeechHelper"
    }

    private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val fishAudioClient = FishAudioClient()

    private var systemTts: TextToSpeech? = null
    private var isSystemTtsInitialized = false

    private var mediaPlayer: MediaPlayer? = null
    private var currentSynthesisJob: Job? = null
    private var onSpeechFinishedCallback: (() -> Unit)? = null

    init {
        try {
            systemTts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize System TTS fallback", e)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = systemTts?.setLanguage(Locale("ru", "RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                systemTts?.setLanguage(Locale.getDefault())
            }

            systemTts?.setSpeechRate(preferences.ttsSpeed)
            systemTts?.setPitch(preferences.ttsPitch)

            systemTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    notifySpeechFinished()
                }

                @Suppress("OVERRIDE_DEPRECATION")
                override fun onError(utteranceId: String?) {
                    notifySpeechFinished()
                }
            })

            isSystemTtsInitialized = true
            Log.d(TAG, "System TTS fallback initialized successfully")
        } else {
            Log.w(TAG, "System TTS Initialization failed ($status)")
        }
    }

    fun speak(text: String, onFinished: (() -> Unit)? = null) {
        stopPlaybackOnly()

        // Clean out emojis, markdown and technical syntax for natural voice
        val voiceText = TextFormatter.formatForVoice(text)
        if (voiceText.isBlank()) {
            onFinished?.invoke()
            return
        }

        onSpeechFinishedCallback = onFinished

        if (preferences.ttsEngine == "fish_audio") {
            speakWithFishAudio(voiceText)
        } else {
            speakWithSystemTts(voiceText)
        }
    }

    private fun speakWithFishAudio(voiceText: String) {
        val apiKey = preferences.fishAudioApiKey
        if (apiKey.isBlank()) {
            Log.w(TAG, "Fish Audio API key is not configured; using System TTS fallback")
            speakWithSystemTts(voiceText)
            return
        }

        currentSynthesisJob = coroutineScope.launch {
            val voiceId = preferences.selectedVoiceReferenceId
            val speed = preferences.ttsSpeed
            val model = preferences.fishAudioModel

            Log.d(TAG, "Synthesizing with Fish Audio: voiceId=$voiceId, model=$model, speed=$speed")

            val audioBytes = fishAudioClient.synthesize(
                text = voiceText,
                apiKey = apiKey,
                referenceId = voiceId,
                speed = speed,
                model = model
            )

            if (audioBytes != null && audioBytes.isNotEmpty()) {
                val tempAudioFile = saveAudioToCache(audioBytes)
                if (tempAudioFile != null) {
                    playAudioFile(tempAudioFile, onFail = {
                        Log.w(TAG, "Fish Audio playback failed, falling back to System TTS")
                        speakWithSystemTts(voiceText)
                    })
                    return@launch
                }
            }

            Log.w(TAG, "Fish Audio synthesis failed or returned empty; using System TTS fallback")
            speakWithSystemTts(voiceText)
        }
    }

    private suspend fun saveAudioToCache(audioBytes: ByteArray): File? = withContext(Dispatchers.IO) {
        try {
            val tempFile = File(context.cacheDir, "jarvis_voice_temp.mp3")
            if (tempFile.exists()) {
                tempFile.delete()
            }
            FileOutputStream(tempFile).use { fos ->
                fos.write(audioBytes)
                fos.flush()
            }
            tempFile
        } catch (e: Exception) {
            Log.e(TAG, "Error writing audio cache file", e)
            null
        }
    }

    private fun playAudioFile(audioFile: File, onFail: () -> Unit) {
        try {
            releaseMediaPlayer()

            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(audioFile.absolutePath)
                setOnPreparedListener { player ->
                    try {
                        player.start()
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to start MediaPlayer playback", e)
                        onFail()
                    }
                }
                setOnCompletionListener {
                    notifySpeechFinished()
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error: what=$what, extra=$extra")
                    onFail()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize MediaPlayer for ${audioFile.name}", e)
            onFail()
        }
    }

    private fun speakWithSystemTts(voiceText: String) {
        if (!isSystemTtsInitialized || systemTts == null) {
            Log.w(TAG, "System TTS is not ready; completing callback")
            notifySpeechFinished()
            return
        }

        try {
            systemTts?.setSpeechRate(preferences.ttsSpeed)
            systemTts?.setPitch(preferences.ttsPitch)

            val utteranceId = "jarvis_tts_${System.currentTimeMillis()}"
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }

            systemTts?.speak(voiceText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        } catch (e: Exception) {
            Log.e(TAG, "System TTS speak error", e)
            notifySpeechFinished()
        }
    }

    private fun notifySpeechFinished() {
        val callback = onSpeechFinishedCallback
        onSpeechFinishedCallback = null
        callback?.invoke()
    }

    private fun stopPlaybackOnly() {
        currentSynthesisJob?.cancel()
        currentSynthesisJob = null
        fishAudioClient.cancelCurrentCall()

        try {
            mediaPlayer?.let {
                if (it.isPlaying) {
                    it.stop()
                }
                it.reset()
                it.release()
            }
        } catch (_: Exception) {}
        mediaPlayer = null

        try {
            systemTts?.stop()
        } catch (_: Exception) {}
    }

    fun stop() {
        onSpeechFinishedCallback = null
        stopPlaybackOnly()
    }

    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.reset()
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
    }

    fun shutdown() {
        stop()
        coroutineScope.cancel()
        releaseMediaPlayer()
        try {
            systemTts?.shutdown()
        } catch (_: Exception) {}
        systemTts = null
        isSystemTtsInitialized = false
    }
}
