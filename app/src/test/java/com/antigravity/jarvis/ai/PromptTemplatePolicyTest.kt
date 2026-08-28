package com.antigravity.jarvis.ai

import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTemplatePolicyTest {
    private val prompt = PromptTemplate.getSystemPrompt()

    @Test
    fun describesAppAgentUiActionSpace() {
        assertTrue(prompt.contains("open_app(app_name)"))
        assertTrue(prompt.contains("tap(element, target, x, y)"))
        assertTrue(prompt.contains("text(input, element, target)"))
        assertTrue(prompt.contains("swipe(direction)"))
        assertTrue(prompt.contains("inspect_screen()"))
        assertTrue(prompt.contains("task_complete(summary)"))
    }

    @Test
    fun enforcesAssistantToneAndPersona() {
        assertTrue(prompt.contains("Категорически запрещено использовать обращения «сэр», «господин», «дворецкий»"))
        assertTrue(prompt.contains("живой, естественный, вежливый и прямой"))
    }
}
