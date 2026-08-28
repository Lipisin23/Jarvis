package com.antigravity.jarvis.tools

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.antigravity.jarvis.service.JarvisWakeActivity
import kotlinx.coroutines.delay

class ScreenStateController(private val context: Context) {
    companion object {
        const val UNLOCK_REQUIRED_MARKER = "[DEVICE_UNLOCK_REQUIRED]"
    }

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

    fun stateDescription(): String = when {
        keyguardManager.isDeviceLocked -> "Экран заблокирован: фоновые инструменты доступны, UI требует разблокировки пользователем."
        !powerManager.isInteractive -> "Экран погашен, но устройство не защищено блокировкой."
        else -> "Экран включён и устройство разблокировано."
    }

    suspend fun prepareForUiAction(): String? {
        if (powerManager.isInteractive && !keyguardManager.isDeviceLocked) return null

        wakeScreenAndShowKeyguard()
        delay(650L)
        if (!keyguardManager.isDeviceLocked) return null

        return AgentRecoveryGuard.tagged(
            AgentActionStatus.BLOCKED,
            "$UNLOCK_REQUIRED_MARKER\n" +
                    "Для работы с интерфейсом телефон нужно разблокировать. Экран уже разбужен. " +
                    "Попросите пользователя разблокировать устройство один раз и прекратите UI-действия; " +
                    "Jarvis автоматически продолжит исходную задачу после системного события разблокировки."
        )
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenAndShowKeyguard() {
        try {
            val screenWakeLock = powerManager.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "Jarvis::ScreenWake"
            )
            screenWakeLock.acquire(3_000L)
        } catch (_: Exception) {}

        try {
            context.startActivity(
                Intent(context, JarvisWakeActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        } catch (_: Exception) {
            // Some OEMs restrict background activity starts. The wake lock still turns
            // the screen on, and the foreground notification remains available.
        }
    }
}
