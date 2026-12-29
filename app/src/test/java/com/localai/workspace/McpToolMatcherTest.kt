package com.localai.workspace

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class McpToolMatcherTest {
    @Test fun ranksByRelevantNameAndRequiresExplicitSafeHints() {
        val tools = JSONArray("""[
            {"name":"search_files","description":"Find matching files","annotations":{"readOnlyHint":true,"destructiveHint":false,"openWorldHint":false}},
            {"name":"delete_files","description":"search files","annotations":{"readOnlyHint":false,"destructiveHint":true,"openWorldHint":false}},
            {"name":"unknown","description":"search files"},
            {"name":"lookup","description":"Search files by keyword","annotations":{"readOnlyHint":true,"destructiveHint":false,"openWorldHint":false}}
        ]""")
        val result = McpToolMatcher.recommend("Please search files", tools)
        assertEquals(listOf("search_files", "lookup"), result.map { it.name })
        assertTrue(result.first().matchedTerms.contains("files"))
    }

    @Test fun rejectsAmbiguousOrMissingHintAndEmptyGoals() {
        val tools = JSONArray("""[{"name":"search","annotations":{"readOnlyHint":true,"destructiveHint":false}}]""")
        assertTrue(McpToolMatcher.recommend("search", tools).isEmpty())
        assertTrue(McpToolMatcher.recommend("the and", tools).isEmpty())
    }

    @Test fun restoresOnlyUnambiguousPreviouslySelectedNames() {
        val tools = JSONArray("""[{"name":"one"},{"name":"duplicate"},{"name":"duplicate"},{"name":"new"}]""")
        assertEquals(setOf(0), McpToolMatcher.restoreSelection(setOf("one", "duplicate", "missing"), tools))
    }
}
