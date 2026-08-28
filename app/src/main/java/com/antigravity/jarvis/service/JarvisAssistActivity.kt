package com.antigravity.jarvis.service

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle

/**
 * Transparent Assist Activity triggered when user:
 * 1. Long-presses Bluetooth headset touch sensor / button
 * 2. Swipes from corner or long-presses Home button (Android Assist gesture)
 * 3. Triggers voice search / hands-free assistant
 */
class JarvisAssistActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Trigger Jarvis Voice interaction
        val serviceIntent = Intent(this, JarvisVoiceService::class.java).apply {
            action = JarvisVoiceService.ACTION_TRIGGER_VOICE
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        // Close activity immediately to let the floating HUD overlay take over
        finish()
    }
}
