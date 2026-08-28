package com.antigravity.jarvis.service

enum class VoiceButtonAction {
    START_LISTENING,
    STOP_CURRENT,
    INTERRUPT_AND_LISTEN
}

object VoiceButtonPolicy {
    fun actionFor(state: JarvisState): VoiceButtonAction = when (state) {
        JarvisState.IDLE_WAKE_WORD -> VoiceButtonAction.START_LISTENING
        JarvisState.SPEAKING -> VoiceButtonAction.INTERRUPT_AND_LISTEN
        JarvisState.CHECKING_WAKE_WORD,
        JarvisState.LISTENING_USER_COMMAND,
        JarvisState.THINKING,
        JarvisState.FOLLOW_UP_WAITING -> VoiceButtonAction.STOP_CURRENT
    }
}
