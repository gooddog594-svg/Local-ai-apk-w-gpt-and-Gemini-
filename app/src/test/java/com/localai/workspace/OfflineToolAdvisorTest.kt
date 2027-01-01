package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class OfflineToolAdvisorTest {
    @Test fun suggestsRelevantToolsWithExplanations() {
        val advice = OfflineToolAdvisor.recommend("Please FORMAT JSON, then count words.")
        assertEquals(setOf(OfflineTool.JSON_FORMAT, OfflineTool.TEXT_STATS), advice.map { it.tool }.toSet())
        assertTrue(advice.all { it.reason.startsWith("Matched task wording:") })
        assertEquals(OfflineTool.CSV_ROWS, OfflineToolAdvisor.recommend("CSV to JSON").single().tool)
        assertEquals(OfflineTool.SHA256, OfflineToolAdvisor.recommend("SHA-256").single().tool)
    }

    @Test fun avoidsUnrelatedMatchesAndBoundsGoal() {
        assertTrue(OfflineToolAdvisor.recommend("Explain the calculatedness of a jsonish object").isEmpty())
        assertTrue(OfflineToolAdvisor.recommend("").isEmpty())
        assertTrue(OfflineToolAdvisor.recommend("Please help").isEmpty())
        assertThrows(IllegalArgumentException::class.java) { OfflineToolAdvisor.recommend("x".repeat(201)) }
        assertThrows(IllegalArgumentException::class.java) { OfflineToolAdvisor.recommend("calculate\u0000") }
    }

    @Test fun returnsAtMostFourDistinctLocalChoices() {
        val advice = OfflineToolAdvisor.recommend("word count format json calculator sha256 unique lines inspect url")
        assertEquals(4, advice.size)
        assertEquals(4, advice.map { it.tool }.distinct().size)
    }
}
