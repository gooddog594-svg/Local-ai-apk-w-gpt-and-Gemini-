package com.localai.workspace

/** Conservative experimental Vulkan eligibility on shared-memory Android GPUs.
 * This is a planning heuristic, not a measurement of VRAM or actual GPU placement.
 */
internal object GpuLoadPolicy {
    private const val MIB = 1024L * 1024
    private const val MAX_MODEL_BYTES = 1024 * MIB
    private const val EXTRA_GPU_HEADROOM = 512 * MIB
    private const val INITIAL_GPU_LAYERS = 8

    enum class Reason(val description: String) {
        ELIGIBLE("Eligible"),
        DISABLED("GPU disabled"),
        NO_VULKAN("Vulkan not advertised"),
        LOW_RAM_PROFILE("Low RAM mode"),
        MODEL_SIZE("Model outside experimental 1 GiB limit"),
        INVALID_CPU_COUNT("CPU count unavailable"),
        MEMORY_PRESSURE("Android reports low memory"),
        CPU_PLAN_UNAVAILABLE("No safe CPU memory plan"),
        EXTRA_HEADROOM("Insufficient extra GPU RAM headroom")
    }

    data class Decision(val layers: Int, val reason: Reason)

    fun decide(buildEnabled: Boolean, vulkanAdvertised: Boolean, modelBytes: Long,
        budget: MemoryBudget, cpuCount: Int, profile: LocalMemoryProfile): Decision {
        fun reject(reason: Reason) = Decision(0, reason)
        if (!buildEnabled) return reject(Reason.DISABLED)
        if (!vulkanAdvertised) return reject(Reason.NO_VULKAN)
        if (profile == LocalMemoryProfile.LOW_RAM) return reject(Reason.LOW_RAM_PROFILE)
        if (modelBytes !in 1..MAX_MODEL_BYTES) return reject(Reason.MODEL_SIZE)
        if (cpuCount < 1) return reject(Reason.INVALID_CPU_COUNT)
        if (budget.lowMemory) return reject(Reason.MEMORY_PRESSURE)
        val cpuPlan = LocalModelPlanner.choose(modelBytes, budget, cpuCount, profile)
            ?: return reject(Reason.CPU_PLAN_UNAVAILABLE)
        val peak = LocalModelPlanner.estimatedBytes(modelBytes, cpuPlan.contextTokens)
        return if (budget.fits(peak + EXTRA_GPU_HEADROOM)) Decision(INITIAL_GPU_LAYERS, Reason.ELIGIBLE)
            else reject(Reason.EXTRA_HEADROOM)
    }

    fun layers(buildEnabled: Boolean, vulkanAdvertised: Boolean, modelBytes: Long,
        budget: MemoryBudget, cpuCount: Int, profile: LocalMemoryProfile): Int =
        decide(buildEnabled, vulkanAdvertised, modelBytes, budget, cpuCount, profile).layers
}
