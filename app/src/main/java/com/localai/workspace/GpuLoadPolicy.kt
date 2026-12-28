package com.localai.workspace

/** Conservative experimental Vulkan eligibility on shared-memory Android GPUs.
 * This is a planning heuristic, not a measurement of VRAM or actual GPU placement.
 */
internal object GpuLoadPolicy {
    private const val MIB = 1024L * 1024
    private const val MAX_MODEL_BYTES = 1024 * MIB
    private const val EXTRA_GPU_HEADROOM = 512 * MIB
    private const val INITIAL_GPU_LAYERS = 8

    fun layers(buildEnabled: Boolean, vulkanAdvertised: Boolean, modelBytes: Long,
        budget: MemoryBudget, cpuCount: Int, profile: LocalMemoryProfile): Int {
        if (!buildEnabled || !vulkanAdvertised || profile == LocalMemoryProfile.LOW_RAM ||
            modelBytes !in 1..MAX_MODEL_BYTES || cpuCount < 1 || budget.lowMemory) return 0
        val cpuPlan = LocalModelPlanner.choose(modelBytes, budget, cpuCount, profile) ?: return 0
        val peak = LocalModelPlanner.estimatedBytes(modelBytes, cpuPlan.contextTokens)
        return if (budget.fits(peak + EXTRA_GPU_HEADROOM)) INITIAL_GPU_LAYERS else 0
    }
}
