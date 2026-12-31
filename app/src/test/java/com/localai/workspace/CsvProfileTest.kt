package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class CsvProfileTest {
    @Test fun countsRaggedRowsAndCellKindsWithoutEchoingValues() {
        val profile = OfflineTools.run(OfflineTool.CSV_PROFILE, "name,value,extra\r\nsecret,1.5,\r\n\"quoted, cell\",2e3\r\nlast,NaN,")
        assertTrue(profile.contains("Rows (including any header): 4"))
        assertTrue(profile.contains("Columns: 3"))
        assertTrue(profile.contains("Rows with fewer than 3 columns: 1"))
        assertTrue(profile.contains("Column 1: numeric=0, other=4, blank=0, missing=0"))
        assertTrue(profile.contains("Column 2: numeric=2, other=2, blank=0, missing=0"))
        assertTrue(profile.contains("Column 3: numeric=0, other=1, blank=2, missing=1"))
        assertFalse(profile.contains("secret"))
        assertFalse(profile.contains("quoted"))
    }

    @Test fun malformedAndOversizedCsvFailsClosed() {
        assertTrue(runCatching { OfflineTools.run(OfflineTool.CSV_PROFILE, "\"unclosed") }.isFailure)
        assertTrue(runCatching { OfflineTools.run(OfflineTool.CSV_PROFILE, "x,".repeat(64)) }.isFailure)
        assertTrue(runCatching { OfflineTools.run(OfflineTool.CSV_PROFILE, "x\n".repeat(257)) }.isFailure)
        assertTrue(runCatching { OfflineTools.run(OfflineTool.CSV_PROFILE, "") }.isFailure)
    }

    @Test fun usableAsAnOfflineRecipeAndOriginalConversionStillWorks() {
        val recipe = OfflineToolRecipe("Profile", listOf(OfflineTool.CSV_PROFILE))
        assertTrue(recipe.run("1,2\n3,4").contains("numeric=2"))
        assertEquals("[[\"1\",\"2\"],[\"3\",\"4\"]]", OfflineTools.run(OfflineTool.CSV_ROWS, "1,2\n3,4"))
    }
}
