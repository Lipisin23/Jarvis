package com.antigravity.jarvis.voice

import java.util.Locale

/** Strict wake phrase matching: punctuation and letter case are ignored, extra words are not. */
object WakePhraseMatcher {
    fun matchesExactly(recognizedText: String, configuredPhrases: List<String>): Boolean {
        val recognized = normalize(recognizedText)
        if (recognized.isBlank()) return false
        return configuredPhrases.any { normalize(it) == recognized }
    }

    internal fun normalize(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace('ё', 'е')
        .map { character ->
            if (character.isLetterOrDigit()) character else ' '
        }
        .joinToString("")
        .trim()
        .replace(Regex("\\s+"), " ")
}
