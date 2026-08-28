package com.antigravity.jarvis.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordProfilesTest {
    @Test
    fun jarvisProfileDoesNotContainOtherBuiltInNames() {
        val words = WakeWordProfiles.resolve(
            assistantName = "Джарвис",
            customWords = "джарвис, дипсик, jarvis, deepseek"
        )

        assertEquals(listOf("джарвис", "жарвис", "jarvis"), words)
        assertFalse("дипсик" in words)
        assertFalse("deepseek" in words)
    }

    @Test
    fun presetContainsOnlyItsOwnRecognitionVariants() {
        assertEquals(listOf("дипсик", "дипсиг", "deepseek"), WakeWordProfiles.aliasesFor("Дипсик"))
        assertEquals(listOf("алиса", "алисса", "alisa"), WakeWordProfiles.aliasesFor("Алиса"))
    }

    @Test
    fun customNameKeepsUserAliasesButDropsOtherPresetFamilies() {
        val words = WakeWordProfiles.resolve("Альфред", "альфи, дипсик, компьютер")

        assertTrue("альфред" in words)
        assertTrue("альфи" in words)
        assertTrue("компьютер" in words)
        assertFalse("дипсик" in words)
    }
}
