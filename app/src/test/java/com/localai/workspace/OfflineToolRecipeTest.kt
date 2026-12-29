package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class OfflineToolRecipeTest {
    @Test fun digestAndDataTools() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", OfflineTools.run(OfflineTool.SHA256, "abc"))
        assertEquals("a\nb", OfflineTools.run(OfflineTool.UNIQUE_LINES, "b\na\nb"))
        assertEquals("a\nz", OfflineTools.run(OfflineTool.JSON_KEYS, """{"z":1,"a":2}"""))
        assertTrue(OfflineTools.run(OfflineTool.URI_INSPECT, "https://example.org/path?secret=abc").contains("Query present: true"))
        assertFalse(OfflineTools.run(OfflineTool.URI_INSPECT, "https://example.org/path?secret=abc").contains("secret"))
    }
    @Test fun pipelineIsBoundedAndDeclarative() {
        val valid = """{"schemaVersion":1,"name":"Clean","steps":["UNIQUE_LINES","TEXT_STATS"]}"""
        assertTrue(OfflineToolRecipe.parse(valid).run("b\na\nb").contains("Lines: 2"))
        listOf(valid.replace("TEXT_STATS", "SHELL"), valid.replace("1,", "2,"), valid.replace("]}","],\"network\":true}"),
            valid.replace("\"UNIQUE_LINES\",\"TEXT_STATS\"", List(6) { "\"TEXT_STATS\"" }.joinToString(","))
        ).forEach { assertTrue(runCatching { OfflineToolRecipe.parse(it) }.isFailure) }
    }
}
