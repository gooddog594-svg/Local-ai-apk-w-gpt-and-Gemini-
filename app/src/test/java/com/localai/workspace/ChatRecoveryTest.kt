package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class ChatRecoveryTest {
    @Test fun reportsOnlyTheLatestUnansweredUserMessage() {
        assertEquals("new", lastUnansweredMessage(listOf("old" to "Local", "answer" to "AI:Local", "new" to "Gemini")))
        assertNull(lastUnansweredMessage(listOf("new" to "Gemini", "answer" to "AI:OpenAI")))
        assertNull(lastUnansweredMessage(emptyList()))
    }
}
