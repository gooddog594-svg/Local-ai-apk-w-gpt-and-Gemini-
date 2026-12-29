package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class SavedToolResultTest {
    private val id = "12345678-1234-1234-1234-123456789abc"
    @Test fun acceptsBoundedExplicitText() {
        val result = SavedToolResult(id, "MCP tool", "Result")
        assertEquals("Result", result.text)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedResult() { SavedToolResult(id, "Offline tool", "x".repeat(4001)) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnexpectedResultKind() { SavedToolResult(id, "secret token", "Result") }
}
