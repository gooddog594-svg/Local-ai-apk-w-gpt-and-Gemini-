package com.localai.workspace

import org.junit.Assert.assertEquals
import org.junit.Test

class GpuLoadPolicyTest {
    private val mib = 1024L * 1024
    private val ample = MemoryBudget(6_144 * mib, 768 * mib, false)
    private val modelBytes = 512 * mib

    private fun layers(enabled: Boolean = true, vulkan: Boolean = true,
        bytes: Long = modelBytes, budget: MemoryBudget = ample, cpus: Int = 8,
        profile: LocalMemoryProfile = LocalMemoryProfile.BALANCED) =
        GpuLoadPolicy.layers(enabled, vulkan, bytes, budget, cpus, profile)

    @Test fun optInWithAmpleMemoryAllowsBoundedOffload() {
        assertEquals(8, layers())
    }

    @Test fun cpuOnlyBuildAndMissingVulkanNeverOffload() {
        assertEquals(0, layers(enabled = false))
        assertEquals(0, layers(vulkan = false))
    }

    @Test fun lowRamModeAndMemoryPressureNeverOffload() {
        assertEquals(0, layers(profile = LocalMemoryProfile.LOW_RAM))
        assertEquals(0, layers(budget = ample.copy(lowMemory = true)))
    }

    @Test fun cpuPlanCanFitWhileGpuHeadroomDoesNot() {
        // 256-token CPU peak = 512 + 384 + 128 MiB, plus the OS reserve.
        val tight = MemoryBudget(1_792 * mib, 768 * mib, false)
        assertEquals(256, LocalModelPlanner.choose(modelBytes, tight, 8)?.contextTokens)
        assertEquals(0, layers(budget = tight))
    }

    @Test fun unsafeInputsAndOversizeModelsStayOnCpu() {
        assertEquals(0, layers(bytes = 0))
        assertEquals(0, layers(bytes = 1_025 * mib))
        assertEquals(0, layers(cpus = 0))
    }
}
