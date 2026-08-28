package com.antigravity.jarvis.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

class SoundEffectManager(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vibratorManager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    /**
     * Plays futuristic dual-tone Jarvis activation chime:
     * Tone 1: 587 Hz (D5) -> Tone 2: 880 Hz (A5) with smooth attack/decay envelope
     */
    fun playActivationSound(onFinished: (() -> Unit)? = null) {
        scope.launch {
            vibrate(40)
            val sampleRate = 44100
            val duration1 = 0.08
            val duration2 = 0.12
            val samples1 = generateTone(sampleRate, 587.33, duration1, 0.5)
            val samples2 = generateTone(sampleRate, 880.00, duration2, 0.7)
            val combined = samples1 + samples2
            playPcmAsync(combined, sampleRate, onFinished)
        }
    }

    /**
     * Plays subtle confirmation/completion sound (Jarvis acknowledged)
     */
    fun playDoneSound() {
        scope.launch {
            val sampleRate = 44100
            val samples = generateTone(sampleRate, 659.25, 0.10, 0.35) // E5
            playPcmAsync(samples, sampleRate, null)
        }
    }

    /**
     * Plays low descending tone for errors or unrecognized commands
     */
    fun playErrorSound() {
        scope.launch {
            vibrate(80)
            val sampleRate = 44100
            val samples1 = generateTone(sampleRate, 440.00, 0.08, 0.4)
            val samples2 = generateTone(sampleRate, 330.00, 0.12, 0.4)
            val combined = samples1 + samples2
            playPcmAsync(combined, sampleRate, null)
        }
    }

    fun shutdown() {
        scope.cancel()
    }

    private fun vibrate(millis: Long) {
        vibrator?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                it.vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                it.vibrate(millis)
            }
        }
    }

    private fun generateTone(
        sampleRate: Int,
        freqHz: Double,
        durationSec: Double,
        maxVolume: Double
    ): ShortArray {
        val numSamples = (durationSec * sampleRate).toInt()
        val buffer = ShortArray(numSamples)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            // Sine wave with harmonic overtone
            val fundamental = sin(2.0 * Math.PI * freqHz * t)
            val harmonic = 0.20 * sin(4.0 * Math.PI * freqHz * t)
            val raw = fundamental + harmonic

            // Attack / Decay envelope
            val envelope = when {
                i < numSamples * 0.15 -> i.toDouble() / (numSamples * 0.15)
                i > numSamples * 0.70 -> (numSamples - i).toDouble() / (numSamples * 0.30)
                else -> 1.0
            }

            val sample = (raw * envelope * maxVolume * Short.MAX_VALUE).toInt()
            buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return buffer
    }

    private suspend fun playPcmAsync(pcmData: ShortArray, sampleRate: Int, onFinished: (() -> Unit)?) {
        val minBufferSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBufferSize, pcmData.size * 2)

        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            audioTrack.write(pcmData, 0, pcmData.size)
            audioTrack.play()

            val playbackDurationMs = (pcmData.size.toDouble() / sampleRate * 1000).toLong() + 50
            delay(playbackDurationMs)
        } finally {
            try {
                audioTrack.stop()
                audioTrack.release()
            } catch (_: Exception) {}
        }

        onFinished?.invoke()
    }
}
