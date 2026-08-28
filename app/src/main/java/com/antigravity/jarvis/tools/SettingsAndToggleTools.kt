package com.antigravity.jarvis.tools

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings

class SettingsAndToggleTools(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun setRingerMode(mode: String): String {
        val m = mode.trim().lowercase()
        return try {
            when {
                m.contains("тихий") || m.contains("без звука") || m.contains("silent") -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !notificationManager.isNotificationPolicyAccessGranted) {
                        openDndSettings()
                        return "Для переключения в режим «Без звука» предоставьте доступ «Не беспокоить» в открывшихся настройках."
                    }
                    audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
                    "Включен режим «Без звука»"
                }
                m.contains("вибро") || m.contains("вибрация") || m.contains("vibrate") -> {
                    audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    "Включен режим «Вибрация»"
                }
                else -> {
                    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    "Включен обычный режим со звуком"
                }
            }
        } catch (e: Exception) {
            "Не удалось изменить режим звонка: ${e.message}"
        }
    }

    fun setVolume(stream: String, percent: Int): String {
        val p = percent.coerceIn(0, 100)
        val streamType = when (stream.trim().lowercase()) {
            "ring", "звонок", "вызов" -> AudioManager.STREAM_RING
            "notification", "уведомления", "уведомление" -> AudioManager.STREAM_NOTIFICATION
            "alarm", "будильник" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }

        val maxVol = audioManager.getStreamMaxVolume(streamType)
        val targetVol = (maxVol * (p / 100f)).toInt().coerceIn(0, maxVol)

        return try {
            audioManager.setStreamVolume(streamType, targetVol, AudioManager.FLAG_SHOW_UI)
            "Громкость ($stream) установлена на $p%"
        } catch (e: Exception) {
            "Не удалось изменить громкость: ${e.message}"
        }
    }

    fun toggleWifi(enable: Boolean?): String {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
            val requestedState = enable?.let { if (it) " для включения" else " для выключения" }.orEmpty()
            "Открываю системное управление Wi-Fi$requestedState"
        } catch (_: Exception) {
            val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Открываю настройки Wi-Fi"
        }
    }

    fun toggleBluetooth(enable: Boolean?): String {
        return try {
            openBluetoothSettings()
            val requestedState = enable?.let { if (it) " для включения" else " для выключения" }.orEmpty()
            "Открываю настройки Bluetooth$requestedState"
        } catch (_: Exception) {
            openBluetoothSettings()
            "Открываю настройки Bluetooth"
        }
    }

    private fun openBluetoothSettings() {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun openDndSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
