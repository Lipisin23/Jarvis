package com.antigravity.jarvis.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadsetTriggerGateTest {
    @Test
    fun oneLongPressTriggersOnlyOnce() {
        val gate = HeadsetTriggerGate(debounceMs = 1_200L)

        assertTrue(gate.shouldTrigger(eventTimeMs = 10_000L, repeatCount = 0))
        assertFalse(gate.shouldTrigger(eventTimeMs = 10_300L, repeatCount = 1))
        assertFalse(gate.shouldTrigger(eventTimeMs = 10_700L, repeatCount = 0))
        assertTrue(gate.shouldTrigger(eventTimeMs = 11_300L, repeatCount = 0))
    }
}
