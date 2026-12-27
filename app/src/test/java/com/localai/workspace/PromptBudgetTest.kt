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
    @Test fun emptyHistory() {
        assertTrue(PromptBudget.recent(emptyList(), 4).isEmpty())
    }
}
