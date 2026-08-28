package com.antigravity.jarvis.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhraseMatcherTest {
    private val configured = listOf("джарвис", "жарвис", "мой помощник")

    @Test
    fun `matches configured phrase ignoring case punctuation and yo`() {
        assertTrue(WakePhraseMatcher.matchesExactly("ДЖАРВИС!", configured))
        assertTrue(WakePhraseMatcher.matchesExactly("  мой, помощник  ", configured))
        assertTrue(WakePhraseMatcher.matchesExactly("всё", listOf("все")))
    }

    @Test
    fun `does not activate when extra words surround wake phrase`() {
        assertFalse(WakePhraseMatcher.matchesExactly("эй джарвис", configured))
        assertFalse(WakePhraseMatcher.matchesExactly("джарвис какая погода", configured))
        assertFalse(WakePhraseMatcher.matchesExactly("похож на джарвис", configured))
    }

    @Test
    fun `does not activate for substrings or blank phrases`() {
        assertFalse(WakePhraseMatcher.matchesExactly("суперджарвис", configured))
        assertFalse(WakePhraseMatcher.matchesExactly("", configured))
        assertFalse(WakePhraseMatcher.matchesExactly("   ", configured))
    }
}
