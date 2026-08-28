package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SystemControlTools(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private var isFlashlightOn = false

    fun toggleFlashlight(enable: Boolean? = null): String {
        if (cameraManager == null) {
            return "Фонарик недоступен на данном устройстве"
        }
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val characteristics = cameraManager.getCameraCharacteristics(id)
                characteristics.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: cameraManager.cameraIdList.firstOrNull() ?: return "Вспышка камеры не найдена"

            val targetState = enable ?: !isFlashlightOn
            cameraManager.setTorchMode(cameraId, targetState)
            isFlashlightOn = targetState
            if (targetState) "Фонарик включен" else "Фонарик выключен"
        } catch (e: CameraAccessException) {
            "Ошибка доступа к камере: ${e.message}"
        } catch (e: Exception) {
            "Не удалось переключить фонарик: ${e.message}"
        }
    }

    fun getBatteryStatus(): String {
        return try {
            val batteryStatusIntent = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val level = batteryStatusIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatusIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = batteryStatusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL

            val batteryPct = if (level >= 0 && scale > 0) {
                (level * 100 / scale.toFloat()).toInt()
            } else {
                -1
            }

            val chargingText = if (isCharging) " (устройство заряжается)" else " (работает от батареи)"
            if (batteryPct >= 0) {
                "Уровень заряда батареи: $batteryPct%$chargingText"
            } else {
                "Информация о батарее недоступна"
            }
        } catch (e: Exception) {
            "Ошибка получения статуса батареи: ${e.message}"
        }
    }

    fun setAlarm(hour: Int, minute: Int, message: String = "Будильник от Jarvis"): String {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val timeStr = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
            "Будильник успешно установлен на $timeStr"
        } catch (e: Exception) {
            "Не удалось установить будильник: ${e.message}"
        }
    }

    fun setTimer(lengthSeconds: Int, message: String = "Таймер от Jarvis"): String {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, lengthSeconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val minutes = lengthSeconds / 60
            val seconds = lengthSeconds % 60
            val timeText = if (minutes > 0) "$minutes мин $seconds сек" else "$seconds сек"
            "Таймер установлен на $timeText"
        } catch (e: Exception) {
            "Не удалось запустить таймер: ${e.message}"
        }
    }

    fun openSettings(settingType: String): String {
        val action = when (settingType.lowercase()) {
            "wifi", "вайфай" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth", "блютуз" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "sound", "звук" -> Settings.ACTION_SOUND_SETTINGS
            "display", "экран" -> Settings.ACTION_DISPLAY_SETTINGS
            "battery", "батарея" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return try {
            val intent = Intent(action).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Открываю настройки ($settingType)"
        } catch (e: Exception) {
            "Не удалось открыть настройки: ${e.message}"
        }
    }

    fun getCurrentDateTime(): String {
        val now = Date()
        val dateFormat = SimpleDateFormat("EEEE, d MMMM yyyy, HH:mm", Locale("ru"))
        return "Текущая дата и время: ${dateFormat.format(now)}"
    }

    fun takeScreenshot(): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для создания скриншота включите Специальные возможности в настройках приложения"
        val success = service.performGlobalScreenshot()
        return if (success) "Скриншот сделан" else "Не удалось сделать скриншот"
    }

    fun lockScreen(): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для блокировки экрана включите Специальные возможности в настройках"
        val success = service.performGlobalLock()
        return if (success) "Экран заблокирован" else "Не удалось заблокировать экран"
    }

    fun pressBack(): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Служба специальных возможностей не активна"
        service.performGlobalBack()
        return "Назад"
    }

    fun pressHome(): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Служба специальных возможностей не активна"
        service.performGlobalHome()
        return "Переход на главный экран"
    }

    fun openNotifications(): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Служба специальных возможностей не активна"
        service.performGlobalNotifications()
        return "Открываю панель уведомлений"
    }

    fun pressKey(key: String): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для нажатия клавиш включите Специальные возможности"
        return when (key.lowercase().trim()) {
            "back", "назад" -> if (service.performGlobalBack()) "Нажата кнопка «Назад»" else "Не удалось нажать «Назад»"
            "home", "домой" -> if (service.performGlobalHome()) "Переход на домашний экран" else "Не удалось открыть домашний экран"
            "recents", "недавние", "меню" -> if (service.performGlobalRecents()) "Открыто меню недавних приложений" else "Не удалось открыть недавние приложения"
            "notifications", "уведомления" -> if (service.performGlobalNotifications()) "Открыта панель уведомлений" else "Не удалось открыть уведомления"
            "quick_settings" -> if (service.performGlobalQuickSettings()) "Открыты быстрые настройки" else "Не удалось открыть настройки"
            "lock" -> if (service.performGlobalLock()) "Экран заблокирован" else "Не удалось заблокировать экран"
            "screenshot" -> if (service.performGlobalScreenshot()) "Скриншот сделан" else "Не удалось сделать скриншот"
            else -> if (service.performGlobalBack()) "Нажата кнопка «Назад» ($key)" else "Клавиша не поддерживается: $key"
        }
    }

    fun clearText(index: Int? = null, target: String? = null): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для очистки поля ввода включите Специальные возможности"
        return service.typeTextIntoField("", target, index)
    }

    fun inspectScreen(): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для просмотра экрана включите Специальные возможности в настройках приложения"
        return service.inspectScreen()
    }

    fun verifyScreen(expectedText: String, absentText: String? = null): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return AgentRecoveryGuard.tagged(
                AgentActionStatus.FAILED,
                "Для проверки результата включите Специальные возможности."
            )
        return service.verifyScreen(expectedText, absentText)
    }

    fun typeTextOnScreen(text: String, targetField: String? = null, index: Int? = null): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для ввода текста включите Специальные возможности в настройках приложения"
        return service.typeTextIntoField(text, targetField, index)
    }

    fun clickElementOnScreen(target: String, index: Int? = null): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для нажатий на экране включите Специальные возможности"
        return service.clickElement(target, index)
    }

    fun scrollScreen(direction: String = "down"): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для прокрутки экрана включите Специальные возможности"
        return service.scrollScreen(direction)
    }

    fun tapCoordinates(x: Float, y: Float): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для нажатия по координатам включите Специальные возможности"
        service.getAutomationBlockReason("tap")?.let { return it }
        val success = service.performTapAt(x, y)
        return if (success) "Нажаты координаты ($x, $y)" else "Не удалось нажать координаты"
    }

    fun getVisibleWebResults(): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для чтения сайтов и результатов поиска включите Специальные возможности"
        return service.getVisibleWebResults()
    }

    suspend fun executeAgentAction(
        actionType: String,
        targetIndex: Int? = null,
        targetText: String? = null,
        inputValue: String? = null,
        direction: String? = null,
        coordinateX: Float? = null,
        coordinateY: Float? = null
    ): String {
        val service = com.antigravity.jarvis.service.JarvisAccessibilityService.instance
            ?: return "Для автономного управления включите Специальные возможности в настройках"
        return service.executeAgentAction(
            actionType,
            targetIndex,
            targetText,
            inputValue,
            direction,
            coordinateX,
            coordinateY
        )
    }
}
