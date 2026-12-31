package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class CloudChatWindowTest {
    @Test fun latestOnlyExcludesEarlierLocalAndRemoteMessages() {
        val saved = listOf("private earlier" to "Local", "private reply" to "AI:Local",
            "earlier online" to "Gemini", "reply" to "AI:Gemini", "latest" to "OpenAI")
        assertEquals(listOf("latest" to "OpenAI"), cloudChatWindow(saved, true))
        assertEquals(saved, cloudChatWindow(saved, false))
        assertEquals(5, saved.size)
    }

    @Test fun recentWindowIsBoundedAndKeepsUnansweredMessage() {
        val saved = List(300) { "old $it" to "Local" } + ("retry" to "Gemini")
        assertEquals(256, cloudChatWindow(saved, false).size)
        assertEquals(saved.last(), cloudChatWindow(saved, false).last())
        assertEquals(listOf(saved.last()), cloudChatWindow(saved, true))
    }

    @Test fun missingUnansweredMessageFailsClosed() {
        for (latestOnly in listOf(true, false)) {
            assertTrue(runCatching { cloudChatWindow(emptyList(), latestOnly) }.isFailure)
            assertTrue(runCatching { cloudChatWindow(listOf("reply" to "AI:Local"), latestOnly) }.isFailure)
        }
    }
}
