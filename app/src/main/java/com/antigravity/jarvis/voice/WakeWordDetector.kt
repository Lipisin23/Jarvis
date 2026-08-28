package com.antigravity.jarvis.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.antigravity.jarvis.data.AppPreferences
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max

class WakeWordDetector(
    private val context: Context,
    private val preferences: AppPreferences,
    private val onVoiceLevelUpdate: ((Float) -> Unit)? = null,
    private val onWakeWordDetected: () -> Unit
) {
    private val TAG = "WakeWordDetector"
    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var consecutiveVoiceChunks = 0

    fun start() {
        isRunning.set(true)
        isPaused.set(false)
        consecutiveVoiceChunks = 0
        startCapture()
    }

    fun stop() {
        isRunning.set(false)
        isPaused.set(false)
        stopCapture()
    }

    fun pause() {
        isPaused.set(true)
        stopCapture()
    }

    fun resume() {
        isRunning.set(true)
        isPaused.set(false)
        consecutiveVoiceChunks = 0
        startCapture()
    }

    @SuppressLint("MissingPermission")
    private fun startCapture() {
        stopCapture()

        if (!isRunning.get() || isPaused.get()) return

        val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        val bufferSize = maxOf(minBufferSize, sampleRate / 10 * 2) // ~100ms chunks

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "Failed to initialize AudioRecord with MIC source")
                return
            }

            audioRecord?.startRecording()
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord start failed", e)
            return
        }

        recordingThread = Thread({
            val audioBuffer = ShortArray(bufferSize / 2)

            while (isRunning.get() && !isPaused.get()) {
                val readCount = audioRecord?.read(audioBuffer, 0, audioBuffer.size) ?: 0
                if (readCount > 0) {
                    processAudioChunk(audioBuffer, readCount)
                }
                try {
                    Thread.sleep(40)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "JarvisBackgroundWakeThread").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun processAudioChunk(buffer: ShortArray, length: Int) {
        var maxAmplitude = 0
        var sumSquares = 0.0
        var zeroCrossings = 0

        for (i in 0 until length) {
            val sample = buffer[i].toInt()
            maxAmplitude = max(maxAmplitude, abs(sample))
            sumSquares += sample * sample

            if (i > 0 && ((buffer[i] >= 0 && buffer[i - 1] < 0) || (buffer[i] < 0 && buffer[i - 1] >= 0))) {
                zeroCrossings++
            }
        }

        val normalizedAmp = maxAmplitude / 32767.0f
        val rms = kotlin.math.sqrt(sumSquares / length)
        val rmsDb = if (rms > 1.0) (20 * kotlin.math.log10(rms)).toFloat() else 0f
        val zcr = zeroCrossings.toFloat() / length

        onVoiceLevelUpdate?.let { update ->
            mainHandler.post { update(rmsDb / 4f) }
        }

        // Voice amplitude threshold based on user sensitivity setting
        val (ampThreshold, requiredChunks) = when (preferences.wakeSensitivity) {
            "high" -> Pair(0.065f, 4)   // High: ~160ms of voice
            "low" -> Pair(0.150f, 7)    // Low: ~280ms of voice
            else -> Pair(0.085f, 5)     // Medium: ~200ms of voice
        }

        // Human speech typically has ZCR between 0.04 and 0.45 (excludes sharp clicks and electric noise)
        val isVoiceFrequency = zcr in 0.03f..0.50f
        val isSpeechEnergy = normalizedAmp > ampThreshold

        if (isSpeechEnergy && isVoiceFrequency) {
            consecutiveVoiceChunks++
            if (consecutiveVoiceChunks >= requiredChunks) {
                consecutiveVoiceChunks = 0
                mainHandler.post {
                    onTriggerDetected()
                }
            }
        } else {
            if (consecutiveVoiceChunks > 0) {
                consecutiveVoiceChunks -= 2
                if (consecutiveVoiceChunks < 0) consecutiveVoiceChunks = 0
            }
        }
    }

    private fun stopCapture() {
        try {
            if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                audioRecord?.stop()
            }
            audioRecord?.release()
        } catch (_: Exception) {}
        audioRecord = null

        try {
            recordingThread?.interrupt()
        } catch (_: Exception) {}
        recordingThread = null
    }

    private fun onTriggerDetected() {
        pause() // Release microphone immediately for SpeechRecognizer
        onWakeWordDetected()
    }
}
