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

    @Test fun builderRoundTripsOrderedStepsAndQuotedNames() {
        val built = OfflineToolRecipe("Report \"A\"", listOf(OfflineTool.CSV_ROWS, OfflineTool.JSON_FORMAT))
        val parsed = OfflineToolRecipe.parse(built.toJson())
        assertEquals(built, parsed)
        assertTrue(parsed.run("a,b").contains("\"b\""))
        assertThrows(IllegalArgumentException::class.java) { built.copy(steps = emptyList()).toJson() }
        assertThrows(IllegalArgumentException::class.java) { built.copy(steps = List(6) { OfflineTool.TEXT_STATS }).toJson() }
    }

    @Test fun csvSupportsQuotedFieldsAndPreservesEmptyCells() {
        val output = OfflineTools.run(OfflineTool.CSV_ROWS, "a,\"b,c\",\r\n\"line\nnext\",\"a\"\"b\",")
        val rows = org.json.JSONArray(output)
        assertEquals(2, rows.length())
        assertEquals("b,c", rows.getJSONArray(0).getString(1))
        assertEquals("line\nnext", rows.getJSONArray(1).getString(0))
        assertEquals("a\"b", rows.getJSONArray(1).getString(1))
        assertEquals("", rows.getJSONArray(1).getString(2))
        assertThrows(IllegalArgumentException::class.java) { OfflineDocuments.csvRows("\"open") }
        assertThrows(IllegalArgumentException::class.java) { OfflineDocuments.csvRows(",".repeat(64)) }
    }

    @Test fun headingOutlineSkipsCodeFences() {
        assertEquals("# Guide\n## Test", OfflineTools.run(OfflineTool.MARKDOWN_OUTLINE,
            "# Guide\n~~~kt\n# hidden\n~~~\n  ## Test\nbody"))
    }
}
