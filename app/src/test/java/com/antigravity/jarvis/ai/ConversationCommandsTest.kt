package com.antigravity.jarvis.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationCommandsTest {
    @Test
    fun recognizesExplicitClearCommands() {
        assertTrue(ConversationCommands.isClearContextRequest("Очисти контекст"))
        assertTrue(ConversationCommands.isClearContextRequest("Джарвис, забудь историю, пожалуйста"))
        assertTrue(ConversationCommands.isClearContextRequest("Начнём новый диалог"))
    }

    @Test
    fun doesNotClearForQuestionsOrLongerUnrelatedRequests() {
        assertFalse(ConversationCommands.isClearContextRequest("Как очистить контекст приложения?"))
        assertFalse(ConversationCommands.isClearContextRequest("Очисти историю браузера"))
        assertFalse(ConversationCommands.isClearContextRequest("Не очищай контекст"))
    }
}
