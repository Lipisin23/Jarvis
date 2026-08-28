package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent

class MediaTools(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun controlMedia(action: String): String {
        return try {
            when (action.lowercase()) {
                "play_pause", "toggle" -> {
                    sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    "Медиа воспроизведение/пауза переключено"
                }
                "play" -> {
                    sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY)
                    "Воспроизведение запущено"
                }
                "pause", "stop" -> {
                    sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PAUSE)
                    "Воспроизведение приостановлено"
                }
                "next", "skip" -> {
                    sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_NEXT)
                    "Включен следующий трек"
                }
                "previous", "prev" -> {
                    sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    "Включен предыдущий трек"
                }
                "volume_up" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val current = getCurrentVolumePercent()
                    "Громкость увеличена (текущая: $current%)"
                }
                "volume_down" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val current = getCurrentVolumePercent()
                    "Громкость уменьшена (текущая: $current%)"
                }
                "mute" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    "Звук отключен"
                }
                "unmute" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    "Звук включен"
                }
                else -> "Неизвестное действие с медиа: $action"
            }
        } catch (e: Exception) {
            "Ошибка управления медиа: ${e.message}"
        }
    }

    fun setVolumePercent(percent: Int): String {
        return try {
            val clamped = percent.coerceIn(0, 100)
            val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val targetVolume = Math.round(maxVolume * (clamped / 100f)).toInt()
            audioManager.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                targetVolume,
                AudioManager.FLAG_SHOW_UI
            )
            "Громкость установлена на $clamped%"
        } catch (e: Exception) {
            "Ошибка установки громкости: ${e.message}"
        }
    }

    private fun getCurrentVolumePercent(): Int {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return if (max > 0) ((current.toFloat() / max) * 100).toInt() else 0
    }

    private fun sendMediaKeyEvent(keyCode: Int) {
        val eventTime = SystemClock.uptimeMillis()
        val downEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
        val upEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0)
        audioManager.dispatchMediaKeyEvent(downEvent)
        audioManager.dispatchMediaKeyEvent(upEvent)
    }
}
