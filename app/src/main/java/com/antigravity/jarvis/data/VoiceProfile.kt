package com.antigravity.jarvis.data

data class VoiceProfile(
    val name: String,
    val referenceId: String,
    val isPreset: Boolean = false
) {
    companion object {
        val PRESET_JARVIS = VoiceProfile(
            name = "Jarvis",
            referenceId = "3fc339d7c6474b11a221708e2a7b1c4b",
            isPreset = true
        )
        val PRESET_MELLSTROY = VoiceProfile(
            name = "Меллстрой",
            referenceId = "0a690dbeb3984a9f88cd39353880775f",
            isPreset = true
        )
        val PRESET_ENGINEER = VoiceProfile(
            name = "Инженер",
            referenceId = "a520c185822d409a98da0939aa47b9a2",
            isPreset = true
        )

        val DEFAULT_PRESETS = listOf(
            PRESET_JARVIS,
            PRESET_MELLSTROY,
            PRESET_ENGINEER
        )
    }
}
