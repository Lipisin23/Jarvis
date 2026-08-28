package com.antigravity.jarvis.service

/** Prevents one physical long press from restarting voice capture several times. */
class HeadsetTriggerGate(private val debounceMs: Long = 1_200L) {
    private var lastAcceptedAt = Long.MIN_VALUE

    @Synchronized
    fun shouldTrigger(eventTimeMs: Long, repeatCount: Int = 0): Boolean {
        if (repeatCount > 0) return false
        if (lastAcceptedAt != Long.MIN_VALUE && eventTimeMs - lastAcceptedAt < debounceMs) return false
        lastAcceptedAt = eventTimeMs
        return true
    }
}
