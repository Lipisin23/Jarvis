package com.antigravity.jarvis.utils

object TextFormatter {

    // Regex to match all unicode emojis, symbols, pictographs, flags
    private val EMOJI_REGEX = Regex(
        "[\\p{So}\\p{Sk}\\p{Cs}\\x{1F300}-\\x{1F9FF}\\x{1FA00}-\\x{1FAFF}\\x{2600}-\\x{26FF}\\x{2700}-\\x{27BF}\\x{FE00}-\\x{FE0F}]",
        RegexOption.IGNORE_CASE
    )

    /**
     * Formats text specifically for TTS voice output:
     * - Strips all emojis so TTS doesn't vocalize emoji names
     * - Strips markdown (bold, italic, headers, code, bullet marks)
     * - Replaces links with clean text or "ссылка"
     * - Normalizes spaces and punctuation for natural sounding speech
     */
    fun formatForVoice(text: String): String {
        var clean = text.replace(Regex("```[\\s\\S]*?```"), "фрагмент кода опущен")
        clean = formatForDisplay(clean)
        clean = clean.replace(Regex("https?://\\S+"), "")

        // Units and currencies get a dedicated spoken form instead of being read as symbols.
        clean = replaceMeasuredValue(clean, Regex("(-?\\d+(?:[.,]\\d+)?)\\s*°\\s*[CcСс]\\b"), "градус", "градуса", "градусов", " Цельсия")
        clean = replaceMeasuredValue(clean, Regex("(-?\\d+(?:[.,]\\d+)?)\\s*°\\s*[Ff]\\b"), "градус", "градуса", "градусов", " Фаренгейта")
        clean = replaceMeasuredValue(clean, Regex("(-?\\d+(?:[.,]\\d+)?)\\s*%"), "процент", "процента", "процентов")
        clean = replaceCurrency(clean, Regex("\\$\\s*(-?\\d+(?:[.,]\\d+)?)"), "доллар", "доллара", "долларов")
        clean = replaceCurrency(clean, Regex("(-?\\d+(?:[.,]\\d+)?)\\s*\\$"), "доллар", "доллара", "долларов")
        clean = replaceCurrency(clean, Regex("(-?\\d+(?:[.,]\\d+)?)\\s*₽"), "рубль", "рубля", "рублей")
        clean = replaceCurrency(clean, Regex("₽\\s*(-?\\d+(?:[.,]\\d+)?)"), "рубль", "рубля", "рублей")
        clean = clean.replace(Regex("€\\s*(-?\\d+(?:[.,]\\d+)?)")) { "${it.groupValues[1]} евро" }
        clean = clean.replace(Regex("(-?\\d+(?:[.,]\\d+)?)\\s*€")) { "${it.groupValues[1]} евро" }
        clean = replaceCurrency(clean, Regex("£\\s*(-?\\d+(?:[.,]\\d+)?)"), "фунт", "фунта", "фунтов")
        clean = replaceCurrency(clean, Regex("¥\\s*(-?\\d+(?:[.,]\\d+)?)"), "юань", "юаня", "юаней")

        clean = clean
            .replace(Regex("(?i)км\\s*/\\s*ч"), "километров в час")
            .replace(Regex("(?i)м\\s*/\\s*с"), "метров в секунду")
            .replace("№", " номер ")
            .replace("+", " плюс ")
            .replace("=", " равно ")
            .replace("&", " и ")
            .replace(Regex("(-?\\d+(?:[.,]\\d+)?)\\s*°")) { "${it.groupValues[1]} градусов" }

        clean = clean.replace(EMOJI_REGEX, "")

        // Lists become short pauses, while leftover markup/pictographs are discarded.
        clean = clean.replace(Regex("(?m)^\\s*[•-]\\s+"), "")
        clean = clean.replace(Regex("(?m)^\\s*\\d+[.)]\\s+"), "")
        clean = clean.replace(Regex("[#*`_~>|]"), "")
        clean = clean.replace(Regex("\\n+"), ". ")
        clean = clean.replace(Regex("\\s{2,}"), " ")
        clean = clean.replace(Regex("\\.{2,}"), ".")

        return clean.trim()
    }

    /**
     * Formats text for HUD overlay & on-screen view:
     * - Removes raw markdown clutter (###, **, _, ```)
     * - Keeps emojis for rich visual appearance
     * - Preserves clean paragraphs
     */
    fun formatForHud(text: String): String = formatForDisplay(text)

    /** Converts provider Markdown into clean screen text without leaking formatting marks. */
    fun formatForDisplay(text: String): String {
        var clean = text.replace("\r\n", "\n")

        clean = clean.replace(Regex("!\\[([^\\]]*)]\\([^)]+\\)"), "$1")
        clean = clean.replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
        clean = clean.replace(Regex("(?m)^\\s*#{1,6}\\s+"), "")
        clean = clean.replace(Regex("(?m)^\\s*>+\\s?"), "")
        clean = clean.replace(Regex("(?m)^\\s*(?:-{3,}|_{3,}|\\*{3,})\\s*$"), "")
        clean = clean.replace(Regex("```[^\\n]*\\n?"), "")
        clean = clean.replace("```", "")
        clean = clean.replace(Regex("`([^`]+)`"), "$1")
        clean = clean.replace(Regex("\\*{2,3}([^*]+)\\*{2,3}"), "$1")
        clean = clean.replace(Regex("_{2,3}([^_]+)_{2,3}"), "$1")
        clean = clean.replace(Regex("~~([^~]+)~~"), "$1")
        clean = clean.replace(Regex("\\*([^*\\n]+)\\*"), "$1")
        clean = clean.replace(Regex("(?<!\\w)_([^_\\n]+)_(?!\\w)"), "$1")
        clean = clean.replace(Regex("(?m)^\\s*[-+*]\\s+"), "• ")

        // Markdown table separators are noise on a phone screen; rows remain readable.
        clean = clean.replace(Regex("(?m)^\\s*\\|?(?:\\s*:?-{3,}:?\\s*\\|)+\\s*$(?:\\n)?"), "")
        clean = clean.lines().joinToString("\n") { line ->
            if (line.trim().startsWith("|") && line.trim().endsWith("|")) {
                line.trim().trim('|').split('|').joinToString(" · ") { it.trim() }
            } else {
                line.trimEnd()
            }
        }

        clean = clean.replace(Regex("\\\\([\\\\`*_{}\\[\\]()#+.!>|~-])"), "$1")
        clean = clean.replace(Regex("[ \\t]{2,}"), " ")
        clean = clean.replace(Regex("\\n{3,}"), "\n\n")
        return clean.trim()
    }

    private fun replaceMeasuredValue(
        text: String,
        regex: Regex,
        one: String,
        few: String,
        many: String,
        suffix: String = ""
    ): String = text.replace(regex) { match ->
        val value = match.groupValues[1]
        "$value ${russianPlural(value, one, few, many)}$suffix"
    }

    private fun replaceCurrency(
        text: String,
        regex: Regex,
        one: String,
        few: String,
        many: String
    ): String = text.replace(regex) { match ->
        val value = match.groupValues[1]
        "$value ${russianPlural(value, one, few, many)}"
    }

    private fun russianPlural(rawNumber: String, one: String, few: String, many: String): String {
        if (rawNumber.contains('.') || rawNumber.contains(',')) return many
        val value = rawNumber.toLongOrNull()?.let { kotlin.math.abs(it) } ?: return many
        val lastTwo = value % 100
        val last = value % 10
        return when {
            lastTwo in 11..14 -> many
            last == 1L -> one
            last in 2..4 -> few
            else -> many
        }
    }
}
