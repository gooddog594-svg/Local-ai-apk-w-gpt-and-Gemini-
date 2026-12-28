package com.localai.workspace

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class McpToolResultTest {
    private fun item(text: String) = JSONObject().put("type", "text").put("text", text)
    @Test fun textAndErrorPreserved() {
        val result = McpToolResult.parse("lookup", JSONObject().put("isError", true)
            .put("content", JSONArray().put(item("Not found"))))
        assertTrue(result.failed)
        assertEquals("Not found", result.text.trim())
        assertFalse(result.omitted)
        assertTrue(result.chatDraft().contains("Not found"))
    }
    @Test fun longTextBounded() {
        val result = McpToolResult.parse("lookup", JSONObject()
            .put("content", JSONArray().put(item("x".repeat(10000)))))
        assertTrue(result.text.length <= 8192)
        assertTrue(result.omitted)
    }
    @Test fun unsupportedContentNotForwarded() {
        val result = McpToolResult.parse("lookup", JSONObject().put("content", JSONArray()
            .put(JSONObject().put("type", "image").put("data", "private-image-data"))
            .put(item("summary"))))
        assertTrue(result.omitted)
        assertFalse(result.chatDraft().contains("private-image-data"))
    }
}
