package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class OfflineToolsTest {
    @Test fun arithmeticRespectsPrecedenceAndParentheses() {
        assertEquals("14.0", OfflineTools.run(OfflineTool.CALCULATOR, "2 + 3 * 4"))
        assertEquals("-10.0", OfflineTools.run(OfflineTool.CALCULATOR, "-(2 + 3) * 2"))
        assertEquals("0.5", OfflineTools.run(OfflineTool.CALCULATOR, "1/2"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun divisionByZeroRejected() { OfflineTools.run(OfflineTool.CALCULATOR, "1/0") }

    @Test(expected = IllegalArgumentException::class)
    fun noCodeExecution() { OfflineTools.run(OfflineTool.CALCULATOR, "print(1)") }

    @Test fun formatsJsonAndCountsTextWithoutNetwork() {
        assertTrue(OfflineTools.run(OfflineTool.JSON_FORMAT, """{"name":"test"}""").contains("test"))
        val stats = OfflineTools.run(OfflineTool.TEXT_STATS, "one two\nthree")
        assertTrue(stats.contains("Words: 3"))
        assertTrue(stats.contains("Lines: 2"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDeepJson() {
        OfflineTools.run(OfflineTool.JSON_FORMAT, "[".repeat(33) + "0" + "]".repeat(33))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTrailingJson() { OfflineTools.run(OfflineTool.JSON_FORMAT, "{} {}") }
}
