package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class LocalResourcePolicyTest {
    @Test fun idleReleaseRespectsOptInAndActiveWork() {
        val threshold = LocalResourcePolicy.IDLE_RELEASE_MS
        assertNull(LocalResourcePolicy.idleReleaseReason(false, true, true, true, 5, threshold))
        assertNull(LocalResourcePolicy.idleReleaseReason(true, false, true, true, 5, threshold))
        assertNull(LocalResourcePolicy.idleReleaseReason(true, true, false, true, 5, threshold))
        assertNull(LocalResourcePolicy.idleReleaseReason(true, true, true, false, 3, threshold - 1))
        assertEquals("model unused for five minutes",
            LocalResourcePolicy.idleReleaseReason(true, true, true, false, 0, threshold))
        assertEquals("Android reports low RAM",
            LocalResourcePolicy.idleReleaseReason(true, true, true, true, 0, 0))
        assertEquals("device temperature is critical",
            LocalResourcePolicy.idleReleaseReason(true, true, true, false, 4, 0))
    }

    @Test fun residentResourceDecisionRechecksThermalAndBattery() {
        val profile = LocalMemoryProfile.HIGH_PERFORMANCE
        assertEquals(LocalResourcePolicy.ResidentDecision(6, false),
            LocalResourcePolicy.residentDecision(6, 8, profile, true, false, 0, false))
        assertEquals(LocalResourcePolicy.ResidentDecision(1, true),
            LocalResourcePolicy.residentDecision(6, 8, profile, true, false, 3, false))
        assertEquals(LocalResourcePolicy.ResidentDecision(2, true),
            LocalResourcePolicy.residentDecision(6, 8, profile, true, false, 0, true))
        assertEquals(LocalResourcePolicy.ResidentDecision(2, false),
            LocalResourcePolicy.residentDecision(2, 8, profile, false, false, 0, false))
        assertThrows(IllegalStateException::class.java) {
            LocalResourcePolicy.residentDecision(4, 8, profile, false, true, 0, false)
        }
        assertThrows(IllegalStateException::class.java) {
            LocalResourcePolicy.residentDecision(4, 8, profile, true, false, 4, false)
        }
    }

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
