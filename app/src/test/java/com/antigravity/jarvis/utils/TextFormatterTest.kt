package com.antigravity.jarvis.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TextFormatterTest {
    @Test
    fun voiceFormattingRemovesMarkdownEmojiAndLinks() {
        val formatted = TextFormatter.formatForVoice(
            "**Готово** ✅ [Открыть](https://example.com) и `проверить`."
        )

        assertEquals("Готово Открыть и проверить.", formatted)
        assertFalse(formatted.contains("http"))
    }

    @Test
    fun hudFormattingKeepsReadableContent() {
        val formatted = TextFormatter.formatForHud("## Ответ\n**Всё работает**")

        assertEquals("Ответ\nВсё работает", formatted)
    }

    @Test
    fun displayFormattingRemovesMarkdownNoiseButKeepsStructure() {
        val formatted = TextFormatter.formatForDisplay(
            "## Погода\n**Сейчас:** 21 °C\n- Ветер\n| Город | Температура |\n|---|---|\n| Омск | 20 °C |"
        )

        assertEquals(
            "Погода\nСейчас: 21 °C\n• Ветер\nГород · Температура\nОмск · 20 °C",
            formatted
        )
    }

    @Test
    fun voiceFormattingPronouncesUnitsAndCurrenciesNaturally() {
        val formatted = TextFormatter.formatForVoice(
            "Температура **21 °C**, скидка 15%, цена $12 и 5 ₽. Скорость 90 км/ч."
        )

        assertEquals(
            "Температура 21 градус Цельсия, скидка 15 процентов, цена 12 долларов и 5 рублей. Скорость 90 километров в час.",
            formatted
        )
    }
}
