package com.antigravity.jarvis.service

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceButtonPolicyTest {
    @Test
    fun idleStartsListeningAndSpeechIsInterrupted() {
        assertEquals(
            VoiceButtonAction.START_LISTENING,
            VoiceButtonPolicy.actionFor(JarvisState.IDLE_WAKE_WORD)
        )
        assertEquals(
            VoiceButtonAction.INTERRUPT_AND_LISTEN,
            VoiceButtonPolicy.actionFor(JarvisState.SPEAKING)
        )
    }

    @Test
    fun repeatedPressStopsListeningOrThinking() {
        listOf(
            JarvisState.CHECKING_WAKE_WORD,
            JarvisState.LISTENING_USER_COMMAND,
            JarvisState.FOLLOW_UP_WAITING,
            JarvisState.THINKING
        ).forEach { state ->
            assertEquals(VoiceButtonAction.STOP_CURRENT, VoiceButtonPolicy.actionFor(state))
        }
    }
}
