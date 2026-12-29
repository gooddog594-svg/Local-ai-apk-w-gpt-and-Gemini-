package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ToolResultBundleTest {
    private fun item(text: String) = SavedToolResult(UUID.randomUUID().toString(), "MCP tool", text)
    @Test fun bundlePreservesGoalAndLabelsUntrustedResults() {
        val results = List(5) { item("x".repeat(4000)) }
        val draft = ToolResultBundle.draft("g".repeat(500), results)
        assertTrue(draft.contains("untrusted evidence"))
        assertTrue(draft.contains("Result 5"))
        assertTrue(draft.contains("truncated"))
        assertTrue(draft.length <= 7600)
    }
    @Test fun duplicateAndOversizedSelectionRejected() {
        val result = item("test")
        assertTrue(runCatching { ToolResultBundle.draft("goal", listOf(result, result)) }.isFailure)
        assertTrue(runCatching { ToolResultBundle.draft("goal", List(6) { item("answer") }) }.isFailure)
    }
}
