package com.localai.workspace

object LocalModelPlanner {
    private const val MIB = 1024L * 1024
    fun estimatedBytes(modelBytes: Long, contextTokens: Int): Long {
        require(modelBytes > 0 && contextTokens > 0)
        return MemoryMonitor.estimatePeak(modelBytes, 384 * MIB, contextTokens * 512L * 1024)
    }
    // Planning heuristic, not an architecture-specific KV cache measurement.
    fun choose(modelBytes: Long, budget: MemoryBudget, cpuCount: Int): InferenceOptions? {
        require(modelBytes > 0 && cpuCount > 0)
        if (budget.lowMemory) return null
        for (tokens in listOf(2048, 1024, 512, 256)) {
            val peak = try {
                estimatedBytes(modelBytes, tokens)
            } catch (_: ArithmeticException) { return null }
            if (budget.fits(peak)) return InferenceOptions(
                contextTokens = tokens,
                maxOutputTokens = minOf(256, tokens / 2),
                threads = (cpuCount / 2).coerceIn(1, 4)
            )
        }
        return null
    }
}
