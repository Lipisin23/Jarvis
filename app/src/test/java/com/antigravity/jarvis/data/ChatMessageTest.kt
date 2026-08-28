package com.antigravity.jarvis.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ChatMessageTest {
    @Test
    fun generatedIdsAreUniqueEvenWithinSameMillisecond() {
        val first = ChatMessage(sender = SenderType.USER, text = "one", timestamp = 1L)
        val second = ChatMessage(sender = SenderType.USER, text = "two", timestamp = 1L)

        assertNotEquals(first.id, second.id)
        assertEquals(1L, first.timestamp)
        assertEquals(1L, second.timestamp)
    }
}
