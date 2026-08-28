package com.antigravity.jarvis.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
    private val secureStore = SecureStringStore(context.applicationContext)
    private val gson = Gson()

    companion object {
        private const val KEY_ASSISTANT_NAME = "assistant_name"
        private const val KEY_CUSTOM_WAKE_WORDS = "custom_wake_words"
        private const val KEY_DEEPSEEK_API_KEY = "deepseek_api_key"
        private const val KEY_DEEPSEEK_MODEL = "deepseek_model" // "deepseek-v4-flash" or "deepseek-v4-flash-vision-exp"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_WAKE_SENSITIVITY = "wake_sensitivity" // "low", "medium", "high"
        private const val KEY_TTS_SPEED = "tts_speed"
        private const val KEY_TTS_PITCH = "tts_pitch"
        private const val KEY_TTS_ENGINE = "tts_engine" // "fish_audio" or "system"
        private const val KEY_SELECTED_VOICE_REF_ID = "selected_voice_ref_id"
        private const val KEY_CUSTOM_VOICES = "custom_voices_json"
        private const val KEY_FISH_AUDIO_MODEL = "fish_audio_model"
        private const val KEY_FISH_AUDIO_API_KEY = "fish_audio_api_key"
        private const val KEY_FOLLOW_UP_TIMEOUT = "follow_up_timeout_sec"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_OPERATION_MODE = "operation_mode" // "phone" or "headset"
    }

    var fishAudioApiKey: String
        get() = getSecretWithMigration(KEY_FISH_AUDIO_API_KEY)
        set(value) = setSecret(KEY_FISH_AUDIO_API_KEY, value)

    var operationMode: String
        get() = prefs.getString(KEY_OPERATION_MODE, "phone") ?: "phone"
        set(value) = prefs.edit().putString(KEY_OPERATION_MODE, value).apply()

    var assistantName: String
        get() = prefs.getString(KEY_ASSISTANT_NAME, "Джарвис") ?: "Джарвис"
        set(value) = prefs.edit().putString(KEY_ASSISTANT_NAME, value.ifBlank { "Джарвис" }).apply()

    var customWakeWords: String
        get() {
            val stored = prefs.getString(KEY_CUSTOM_WAKE_WORDS, "").orEmpty()
            return WakeWordProfiles.editorValue(assistantName, stored)
        }
        set(value) = prefs.edit().putString(KEY_CUSTOM_WAKE_WORDS, value).apply()

    var deepSeekApiKey: String
        get() = getSecretWithMigration(KEY_DEEPSEEK_API_KEY)
        set(value) = setSecret(KEY_DEEPSEEK_API_KEY, value)

    var deepSeekModel: String
        get() = prefs.getString(KEY_DEEPSEEK_MODEL, "deepseek-v4-flash") ?: "deepseek-v4-flash"
        set(value) = prefs.edit().putString(KEY_DEEPSEEK_MODEL, value).apply()

    var isWakeWordEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, value).apply()

    var wakeSensitivity: String
        get() = prefs.getString(KEY_WAKE_SENSITIVITY, "medium") ?: "medium"
        set(value) = prefs.edit().putString(KEY_WAKE_SENSITIVITY, value).apply()

    var ttsSpeed: Float
        get() = prefs.getFloat(KEY_TTS_SPEED, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_TTS_SPEED, value).apply()

    var ttsPitch: Float
        get() = prefs.getFloat(KEY_TTS_PITCH, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_TTS_PITCH, value).apply()

    var ttsEngine: String
        get() = prefs.getString(KEY_TTS_ENGINE, "fish_audio") ?: "fish_audio"
        set(value) = prefs.edit().putString(KEY_TTS_ENGINE, value).apply()

    var selectedVoiceReferenceId: String
        get() = prefs.getString(KEY_SELECTED_VOICE_REF_ID, VoiceProfile.PRESET_JARVIS.referenceId)
            ?: VoiceProfile.PRESET_JARVIS.referenceId
        set(value) = prefs.edit().putString(KEY_SELECTED_VOICE_REF_ID, value).apply()

    var fishAudioModel: String
        get() = prefs.getString(KEY_FISH_AUDIO_MODEL, "s2.1-pro-free") ?: "s2.1-pro-free"
        set(value) = prefs.edit().putString(KEY_FISH_AUDIO_MODEL, value).apply()

    fun getAllVoices(): List<VoiceProfile> {
        val customVoices = getCustomVoices()
        return VoiceProfile.DEFAULT_PRESETS + customVoices
    }

    fun getCustomVoices(): List<VoiceProfile> {
        val json = prefs.getString(KEY_CUSTOM_VOICES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<VoiceProfile>>() {}.type
            gson.fromJson<List<VoiceProfile>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addCustomVoice(name: String, referenceId: String) {
        val cleanName = name.trim()
        val cleanRefId = referenceId.trim()
        if (cleanName.isBlank() || cleanRefId.isBlank()) return
        val current = getCustomVoices().toMutableList()
        current.removeAll { it.referenceId.equals(cleanRefId, ignoreCase = true) }
        current.add(VoiceProfile(name = cleanName, referenceId = cleanRefId, isPreset = false))
        prefs.edit().putString(KEY_CUSTOM_VOICES, gson.toJson(current)).apply()
    }

    fun deleteCustomVoice(referenceId: String) {
        val current = getCustomVoices().toMutableList()
        current.removeAll { it.referenceId.equals(referenceId, ignoreCase = true) }
        prefs.edit().putString(KEY_CUSTOM_VOICES, gson.toJson(current)).apply()
        if (selectedVoiceReferenceId.equals(referenceId, ignoreCase = true)) {
            selectedVoiceReferenceId = VoiceProfile.PRESET_JARVIS.referenceId
        }
    }

    fun getSelectedVoice(): VoiceProfile {
        val all = getAllVoices()
        return all.firstOrNull { it.referenceId.equals(selectedVoiceReferenceId, ignoreCase = true) }
            ?: VoiceProfile.PRESET_JARVIS
    }

    var followUpTimeoutSec: Int
        get() = prefs.getInt(KEY_FOLLOW_UP_TIMEOUT, 6)
        set(value) = prefs.edit().putInt(KEY_FOLLOW_UP_TIMEOUT, value).apply()

    var isOverlayEnabled: Boolean
        get() = prefs.getBoolean(KEY_OVERLAY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_OVERLAY_ENABLED, value).apply()

    fun getActiveApiKey(): String {
        return deepSeekApiKey
    }

    private fun getSecretWithMigration(key: String): String {
        secureStore.getString(key)?.let { return it }

        val legacyValue = prefs.getString(key, "").orEmpty()
        if (legacyValue.isNotBlank()) {
            secureStore.putString(key, legacyValue)
            prefs.edit().remove(key).apply()
        }
        return legacyValue
    }

    private fun setSecret(key: String, value: String) {
        secureStore.putString(key, value.trim())
        prefs.edit().remove(key).apply()
    }

    fun getWakeWordList(): List<String> {
        return WakeWordProfiles.resolve(assistantName, customWakeWords)
    }
}
