package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class MemoryBudgetTest {
    @Test fun reservesSystemMemory() {
        val budget = MemoryBudget(2048, 768, false)
        assertEquals(1280L, budget.usableBytes)
        assertTrue(budget.fits(1280))
        assertFalse(budget.fits(1281))
    }
    @Test fun rejectsLowMemory() {
        assertFalse(MemoryBudget(2048, 768, true).fits(1))
    }
    @Test fun clampsExhaustedBudget() {
        val budget = MemoryBudget(100, 768, false)
        assertEquals(0L, budget.usableBytes)
        assertFalse(budget.fits(1))
        assertFalse(budget.fits(0))
        assertFalse(budget.fits(-1))
    }
    @Test fun addsPeakComponents() {
        assertEquals(600L, MemoryMonitor.estimatePeak(100, 200, 300))
    }
    @Test(expected = ArithmeticException::class)
    fun rejectsOverflow() {
        MemoryMonitor.estimatePeak(Long.MAX_VALUE, 1, 0)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeInput() {
        MemoryMonitor.estimatePeak(-1, 0, 0)
    }
}
