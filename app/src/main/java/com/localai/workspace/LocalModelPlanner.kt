package com.localai.workspace

enum class LocalMemoryProfile(val contextCap: Int, val label: String, val maxThreads: Int = 4, val cpuOnly: Boolean = false) {
    LOW_RAM(2048, "Low RAM", cpuOnly = true), BALANCED(4096, "Balanced"), LONG_CONTEXT(10240, "Long context"),
    BATTERY_SAVER(2048, "Battery saver", maxThreads = 2, cpuOnly = true),
    ADAPTIVE(10240, "Adaptive"), HIGH_PERFORMANCE(4096, "High performance", maxThreads = 6),
    LARGE_MODEL(1024, "Large model (short context, CPU)", maxThreads = 3, cpuOnly = true);

    fun threads(cpuCount: Int): Int {
        require(cpuCount > 0)
        val target = if (this == HIGH_PERFORMANCE) (cpuCount - 2).coerceAtLeast(1) else cpuCount / 2
        return target.coerceIn(1, minOf(cpuCount, maxThreads))
    }
    companion object {
        fun fromSaved(value: String?): LocalMemoryProfile = entries.firstOrNull { it.name == value } ?: BALANCED
    }
}

/** The native bridge reports a conservative estimate, not measured allocated KV memory. */
internal data class ModelMemoryShape(val trainingContext: Int, val bytesPerToken: Long) {
    val usableBytesPerToken get() = bytesPerToken.takeIf { it in 1..(16L * 1024 * 1024) } ?: LocalModelPlanner.UNKNOWN_BYTES_PER_TOKEN
}

object LocalModelPlanner {
    private const val MIB = 1024L * 1024
    internal const val UNKNOWN_BYTES_PER_TOKEN = 512L * 1024
    fun estimatedBytes(modelBytes: Long, contextTokens: Int): Long = estimate(modelBytes, contextTokens, UNKNOWN_BYTES_PER_TOKEN)
    internal fun estimate(modelBytes: Long, contextTokens: Int, bytesPerToken: Long): Long {
        require(modelBytes >= 0 && contextTokens > 0 && bytesPerToken > 0)
        return MemoryMonitor.estimatePeak(modelBytes, 384 * MIB, Math.multiplyExact(contextTokens.toLong(), bytesPerToken))
    }

    fun choose(modelBytes: Long, budget: MemoryBudget, cpuCount: Int, profile: LocalMemoryProfile = LocalMemoryProfile.BALANCED): InferenceOptions? =
        candidates(modelBytes, budget, cpuCount, profile, null).firstOrNull()

    internal fun candidates(modelBytes: Long, budget: MemoryBudget, cpuCount: Int, profile: LocalMemoryProfile,
        shape: ModelMemoryShape?): List<InferenceOptions> {
        require(modelBytes > 0 && cpuCount > 0)
        if (budget.lowMemory) return emptyList()
        val cap = minOf(profile.contextCap, shape?.trainingContext?.takeIf { it > 0 } ?: profile.contextCap) / 256 * 256
        // Try finer-grained context sizes rather than sacrificing thousands of tokens at once.
        val sizes = (listOf(cap, 10240, 9216, 8192, 7168, 6144, 5120, 4096, 3584, 3072, 2560, 2048, 1792, 1536, 1280, 1024, 768, 512, 256)).distinct().filter { it in 256..cap }.sortedDescending()
        val perToken = shape?.usableBytesPerToken ?: UNKNOWN_BYTES_PER_TOKEN
        return sizes.mapNotNull { tokens ->
            val peak = try { estimate(modelBytes, tokens, perToken) } catch (_: ArithmeticException) { return@mapNotNull null }
            if (!budget.fits(peak)) null else InferenceOptions(contextTokens = tokens, maxOutputTokens = minOf(256, tokens / 2),
                threads = profile.threads(cpuCount))
        }
    }
}
