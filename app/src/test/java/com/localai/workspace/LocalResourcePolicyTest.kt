package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class LocalResourcePolicyTest {
    @Test fun preservesHeadroomAndRejectsOverflow() {
        val mib = 1024L * 1024
        val budget = MemoryBudget(6000*mib, 768*mib, false)
        assertEquals(0L, LocalResourcePolicy.minimumShortfall(4096*mib, budget))
        assertEquals(280*mib, LocalResourcePolicy.minimumShortfall(5000*mib, budget))
        assertNull(LocalResourcePolicy.minimumShortfall(Long.MAX_VALUE, budget))
        assertNull(LocalResourcePolicy.minimumShortfall(1, budget.copy(lowMemory = true)))
    }

    @Test fun limitsCpuAndStopsAtCriticalHeat() {
        assertEquals(4, LocalResourcePolicy.cpuBudget(8, 0, true))
        assertEquals(2, LocalResourcePolicy.cpuBudget(8, 3, true))
        assertEquals(1, LocalResourcePolicy.cpuBudget(1, 2, false))
        LocalResourcePolicy.checkReady(false, 3)
        assertThrows(IllegalStateException::class.java) { LocalResourcePolicy.checkReady(false, 4) }
        assertThrows(IllegalStateException::class.java) { LocalResourcePolicy.checkReady(true, 0) }
    }
}
