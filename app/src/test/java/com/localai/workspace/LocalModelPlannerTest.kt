package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class LocalModelPlannerTest {
    private val mib = 1024L * 1024
    @Test fun ampleMemory() {
        val options = LocalModelPlanner.choose(1024*mib, MemoryBudget(4096*mib, 768*mib, false), 8)
        assertEquals(2048, options?.contextTokens)
        assertEquals(4, options?.threads)
    }
    @Test fun smallerContext() {
        assertEquals(512, LocalModelPlanner.choose(1024*mib, MemoryBudget(2500*mib, 768*mib, false), 2)?.contextTokens)
    }
    @Test fun lowMemoryRejected() {
        assertNull(LocalModelPlanner.choose(mib, MemoryBudget(4096*mib, 768*mib, true), 8))
    }
    @Test fun oversizedModelRejected() {
        assertNull(LocalModelPlanner.choose(Long.MAX_VALUE, MemoryBudget(4096*mib, 768*mib, false), 8))
    }
    @Test fun lowRamProfileCapsContextEvenWithAmpleMemory() {
        val budget = MemoryBudget(8192*mib, 768*mib, false)
        assertEquals(512, LocalModelPlanner.choose(1024*mib, budget, 8, LocalMemoryProfile.LOW_RAM)?.contextTokens)
        assertEquals(2048, LocalModelPlanner.choose(1024*mib, budget, 8, LocalMemoryProfile.BALANCED)?.contextTokens)
        assertEquals(LocalMemoryProfile.BALANCED, LocalMemoryProfile.fromSaved("invalid"))
        assertEquals(LocalMemoryProfile.LOW_RAM, LocalMemoryProfile.fromSaved("LOW_RAM"))
    }
    @Test fun largerContextRequiresMoreMemory() {
        val small = LocalModelPlanner.estimatedBytes(1024L * 1024, 256)
        val large = LocalModelPlanner.estimatedBytes(1024L * 1024, 2048)
        assertTrue(large > small)
        assertEquals((2048L - 256) * 512 * 1024, large - small)
    }
}
