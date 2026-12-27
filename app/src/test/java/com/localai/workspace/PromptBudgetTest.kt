package com.localai.workspace
import org.junit.Assert.*
import org.junit.Test

class PromptBudgetTest {
    private fun msg(s: String) = InferenceMessage(InferenceMessage.Role.USER, s)
    @Test fun recentMessagesRetained() {
        assertEquals(listOf(msg("bb"), msg("cc")), PromptBudget.recent(listOf(msg("aa"), msg("bb"), msg("cc")), 4))
    }
    @Test fun oversizedLatestMessageRejected() {
        assertTrue(PromptBudget.recent(listOf(msg("long")), 2).isEmpty())
    }
    @Test fun localChatRejectsTooLongLatestMessage() {
        assertThrows(IllegalArgumentException::class.java) {
            PromptBudget.forLocalChat(listOf(msg("long")), 3)
        }
    }
    @Test fun localChatDropsOrphanedAssistantMessage() {
        val assistant = InferenceMessage(InferenceMessage.Role.ASSISTANT, "ok")
        assertEquals(listOf(msg("new")), PromptBudget.forLocalChat(listOf(msg("older"), assistant, msg("new")), 5))
    }
    @Test fun localChatCombinesUnansweredUserTurns() {
        assertEquals(listOf(msg("first\n\nsecond")), PromptBudget.forLocalChat(listOf(msg("first"), msg("second"))))
    }
    @Test fun localChatRequiresFinalUserMessage() {
        val assistant = InferenceMessage(InferenceMessage.Role.ASSISTANT, "ok")
        assertThrows(IllegalArgumentException::class.java) {
            PromptBudget.forLocalChat(listOf(assistant))
        }
    }
    @Test fun invalidHistoricalMessagesAreSkipped() {
        assertEquals(listOf(msg("new")), PromptBudget.forLocalChat(listOf(msg(" "), msg("bad\u0000"), msg("new"))))
    }
    @Test fun nullInLatestMessageRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            PromptBudget.forLocalChat(listOf(msg("bad\u0000")))
        }
    }
    @Test fun emptyHistory() {
        assertTrue(PromptBudget.recent(emptyList(), 4).isEmpty())
    }
}
