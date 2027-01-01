package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class ChatRecoveryTest {
    @Test fun reportsOnlyTheLatestUnansweredUserMessage() {
        assertEquals("new", lastUnansweredMessage(listOf("old" to "Local", "answer" to "AI:Local", "new" to "Gemini")))
        assertNull(lastUnansweredMessage(listOf("new" to "Gemini", "answer" to "AI:OpenAI")))
        assertNull(lastUnansweredMessage(emptyList()))
    }
    @Test fun requestAttemptPreservesContextAndAttachmentWarning() {
        val latest = RequestAttempt("Gemini", "test-model", RecoveryContext.LATEST_ONLY, true)
        assertTrue(latest.latestOnly)
        assertTrue(latest.summary().contains("Attachment was selected"))
        assertTrue(latest.summary().contains("Latest user message only"))
        assertFalse(RequestAttempt("Local", "model.gguf", RecoveryContext.RECENT, false).latestOnly)
    }

    @Test fun invalidRecoveryMetadataIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { RequestAttempt("Other", "", RecoveryContext.RECENT, false) }
        assertThrows(IllegalArgumentException::class.java) { RequestAttempt("Local", "", RecoveryContext.RECENT, true) }
        assertThrows(IllegalArgumentException::class.java) { RequestAttempt("OpenAI", "", RecoveryContext.CPU_SINGLE, false) }
        assertThrows(IllegalArgumentException::class.java) { RequestAttempt("Local", "x".repeat(257), RecoveryContext.RECENT, false) }
    }
}
