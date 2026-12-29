package com.localai.workspace

internal object LocalResourcePolicy {
    fun checkReady(lowMemory: Boolean, thermal: Int) {
        check(!lowMemory) { "Android reports low RAM. Free memory and retry." }
        check(thermal < 4) { "Phone temperature is critical. Let it cool before retrying." }
    }

    fun cpuBudget(cpus: Int, thermal: Int, saving: Boolean): Int {
        require(cpus > 0)
        return when {
            thermal >= 3 -> minOf(cpus, 2)
            saving || thermal >= 2 -> minOf(cpus, 4)
            else -> cpus
        }
    }

    fun minimumShortfall(modelBytes: Long, budget: MemoryBudget): Long? {
        if (modelBytes <= 0 || budget.lowMemory) return null
        return try {
            (LocalModelPlanner.estimatedBytes(modelBytes, 256) - budget.usableBytes).coerceAtLeast(0)
        } catch (_: ArithmeticException) { null }
    }
}
