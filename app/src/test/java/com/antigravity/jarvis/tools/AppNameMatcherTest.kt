package com.antigravity.jarvis.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNameMatcherTest {
    private val apps = listOf(
        AppMatchCandidate("Discord", "com.discord", listOf("дискорд")),
        AppMatchCandidate("Telegram", "org.telegram.messenger", listOf("телега", "телеграм")),
        AppMatchCandidate("Google Maps", "com.google.android.apps.maps", listOf("гугл карты"))
    )

    @Test
    fun matchesCyrillicRenderingOfLatinName() {
        val ranked = AppNameMatcher.rank("дискорд", apps)
        assertEquals("Discord", ranked.first().candidate.name)
        assertTrue(AppNameMatcher.isConfident(ranked))
    }

    @Test
    fun matchesSlangAliasAndSmallSpeechError() {
        assertEquals("Telegram", AppNameMatcher.rank("телега", apps).first().candidate.name)
        assertEquals("Discord", AppNameMatcher.rank("дискордд", apps).first().candidate.name)
    }

    @Test
    fun rejectsUnrelatedOrAmbiguousName() {
        assertFalse(AppNameMatcher.isConfident(AppNameMatcher.rank("непонятная программа", apps)))
        val ambiguous = listOf(
            AppMatchCandidate("Maps One", "one.maps", listOf("карты")),
            AppMatchCandidate("Maps Two", "two.maps", listOf("карты"))
        )
        assertFalse(AppNameMatcher.isConfident(AppNameMatcher.rank("карты", ambiguous)))
    }
}
