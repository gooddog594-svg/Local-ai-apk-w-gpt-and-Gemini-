package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class LocalModelPlannerTest {
    private val mib = 1024L * 1024
    @Test fun ampleMemory() {
        val options = LocalModelPlanner.choose(1024*mib, MemoryBudget(4096*mib, 768*mib, false), 8)
        assertEquals(3584, options?.contextTokens)
        assertEquals(4, options?.threads)
    }
    @Test fun smallerContext() {
        assertEquals(512, LocalModelPlanner.choose(1024*mib, MemoryBudget(2500*mib, 768*mib, false), 2)?.contextTokens)
    }
    @Test fun intermediateContextUsesAvailableMemory() {
        val budget = MemoryBudget(3000*mib, 768*mib, false)
        val options = LocalModelPlanner.choose(1024*mib, budget, 8)
        assertEquals(1536, options?.contextTokens)
        assertTrue(budget.fits(LocalModelPlanner.estimatedBytes(1024*mib, 1536)))
        assertFalse(budget.fits(LocalModelPlanner.estimatedBytes(1024*mib, 2048)))
    }
    @Test fun lowMemoryRejected() {
        assertNull(LocalModelPlanner.choose(mib, MemoryBudget(4096*mib, 768*mib, true), 8))
    }
    @Test fun oversizedModelRejected() {
        assertNull(LocalModelPlanner.choose(Long.MAX_VALUE, MemoryBudget(4096*mib, 768*mib, false), 8))
    }
    @Test fun lowRamProfileCapsContextEvenWithAmpleMemory() {
        val budget = MemoryBudget(8192*mib, 768*mib, false)
        assertEquals(2048, LocalModelPlanner.choose(1024*mib, budget, 8, LocalMemoryProfile.LOW_RAM)?.contextTokens)
        assertEquals(4096, LocalModelPlanner.choose(1024*mib, budget, 8, LocalMemoryProfile.BALANCED)?.contextTokens)
        assertEquals(LocalMemoryProfile.BALANCED, LocalMemoryProfile.fromSaved("invalid"))
        assertEquals(LocalMemoryProfile.LOW_RAM, LocalMemoryProfile.fromSaved("LOW_RAM"))
    }
    @Test fun smallModelGeometryAllowsTenThousandTokens() {
        val budget = MemoryBudget(3500*mib, 768*mib, false)
        val shape = ModelMemoryShape(32768, 32768)
        val opts = LocalModelPlanner.candidates(600*mib, budget, 8, LocalMemoryProfile.LONG_CONTEXT, shape)
        assertEquals(10240, opts.first().contextTokens)
        assertTrue(opts.zipWithNext().all { (a,b) -> a.contextTokens > b.contextTokens })
        assertTrue(opts.all { budget.fits(LocalModelPlanner.estimate(600*mib, it.contextTokens, shape.usableBytesPerToken)) })
        val unknown = LocalModelPlanner.candidates(600*mib, budget, 8, LocalMemoryProfile.LONG_CONTEXT, ModelMemoryShape(32768, 0))
        assertTrue(unknown.first().contextTokens < 10240)
    }
    @Test fun trainedContextAndLowMemoryAreRespected() {
        val budget = MemoryBudget(8192*mib, 768*mib, false)
        assertEquals(3072, LocalModelPlanner.candidates(600*mib, budget, 8, LocalMemoryProfile.LONG_CONTEXT, ModelMemoryShape(3072, 32768)).first().contextTokens)
        assertTrue(LocalModelPlanner.candidates(600*mib, budget.copy(lowMemory = true), 8, LocalMemoryProfile.LONG_CONTEXT, ModelMemoryShape(32768, 32768)).isEmpty())
        assertEquals(LocalModelPlanner.UNKNOWN_BYTES_PER_TOKEN, ModelMemoryShape(32768, Long.MAX_VALUE).usableBytesPerToken)
    }
    @Test fun fineGrainedContextUsesBudgetWithoutExceedingIt() {
        val model = 600*mib
        val shape = ModelMemoryShape(32768, 32768)
        val reserve = 768*mib
        val budget = MemoryBudget(LocalModelPlanner.estimate(model, 9216, shape.usableBytesPerToken) + reserve, reserve, false)
        val candidates = LocalModelPlanner.candidates(model, budget, 8, LocalMemoryProfile.LONG_CONTEXT, shape)
        assertEquals(9216, candidates.first().contextTokens)
        assertTrue(candidates.all { budget.fits(LocalModelPlanner.estimate(model, it.contextTokens, shape.usableBytesPerToken)) })
        assertFalse(budget.fits(LocalModelPlanner.estimate(model, 10240, shape.usableBytesPerToken)))
    }
    @Test fun largerContextRequiresMoreMemory() {
        val small = LocalModelPlanner.estimatedBytes(1024L * 1024, 256)
        val large = LocalModelPlanner.estimatedBytes(1024L * 1024, 2048)
        assertTrue(large > small)
        assertEquals((2048L - 256) * 512 * 1024, large - small)
    }

    @Test fun batterySaverLimitsThreadsAndContext() {
        val budget = MemoryBudget(8192*mib, 768*mib, false)
        val options = LocalModelPlanner.choose(400*mib, budget, 8, LocalMemoryProfile.BATTERY_SAVER)
        assertEquals(2048, options?.contextTokens)
        assertEquals(2, options?.threads)
        assertTrue(LocalMemoryProfile.BATTERY_SAVER.cpuOnly)
    }

    @Test fun largeModelProfileReducesContextButNeverBypassesRamChecks() {
        val budget = MemoryBudget(6144*mib, 768*mib, false)
        val weights = 4096*mib
        val options = LocalModelPlanner.choose(weights, budget, 8, LocalMemoryProfile.LARGE_MODEL)
        assertEquals(1024, options?.contextTokens)
        assertEquals(3, options?.threads)
        assertTrue(LocalMemoryProfile.LARGE_MODEL.cpuOnly)
        assertTrue(budget.fits(LocalModelPlanner.estimatedBytes(weights, 1024)))
        assertNull(LocalModelPlanner.choose(6000*mib, budget, 8, LocalMemoryProfile.LARGE_MODEL))
        assertNull(LocalModelPlanner.choose(weights, budget.copy(lowMemory = true), 8, LocalMemoryProfile.LARGE_MODEL))
        assertEquals(LocalMemoryProfile.LARGE_MODEL, LocalMemoryProfile.fromSaved("LARGE_MODEL"))
    }
    @Test fun highPerformanceStillRespectsAvailableCpuCount() {
        assertEquals(6, LocalMemoryProfile.HIGH_PERFORMANCE.threads(8))
        assertEquals(1, LocalMemoryProfile.HIGH_PERFORMANCE.threads(2))
        assertEquals(1, LocalMemoryProfile.ADAPTIVE.threads(1))
        assertEquals(10240, LocalMemoryProfile.ADAPTIVE.contextCap)
    }
}
