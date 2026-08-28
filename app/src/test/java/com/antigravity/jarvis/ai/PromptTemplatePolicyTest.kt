package com.antigravity.jarvis.ai

import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTemplatePolicyTest {
    private val prompt = PromptTemplate.getSystemPrompt()

    @Test
    fun allowsSensitiveButLawfulTopicsAndExactText() {
        assertTrue(prompt.contains("СВОБОДНЫЙ РЕЖИМ БЕЗ ИЗБЫТОЧНОЙ ЦЕНЗУРЫ"))
        assertTrue(prompt.contains("Не отказывай только из-за мата"))
        assertTrue(prompt.contains("ПОИСК И ВВОД ТЕКСТА — ЭТО ДОСЛОВНАЯ ТРАНСПОРТИРОВКА ДАННЫХ"))
        assertTrue(prompt.contains("Не морализируй, не цензурируй, не дописывай и не перефразируй сообщение"))
        assertTrue(prompt.contains("я не могу это искать/писать"))
        assertTrue(prompt.contains("Различай обсуждение от действия"))
    }

    @Test
    fun retainsNarrowHighRiskBoundaries() {
        assertTrue(prompt.contains("практически облегчает серьёзный вред"))
        assertTrue(prompt.contains("парольные поля, секреты, финансовое подтверждение"))
        assertTrue(prompt.contains("блокируй только вредную часть"))
    }

    @Test
    fun describesAutomaticOfflineModeWithoutInventingNetworkResults() {
        assertTrue(prompt.contains("АВТОМАТИЧЕСКИЙ ОФЛАЙН-РЕЖИМ"))
        assertTrue(prompt.contains("не выдумывай результат"))
        assertTrue(prompt.contains("Локальные действия с приложениями"))
    }
}
