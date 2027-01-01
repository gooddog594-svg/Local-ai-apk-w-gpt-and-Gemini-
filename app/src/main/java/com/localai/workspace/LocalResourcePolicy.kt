package com.localai.workspace

internal object LocalResourcePolicy {
    const val IDLE_RELEASE_MS = 5 * 60 * 1000L

    /** Only manages idle resident weights; never aborts a request or clears persistent data. */
    fun idleReleaseReason(enabled: Boolean, modelLoaded: Boolean, idle: Boolean,
                          lowMemory: Boolean, thermal: Int, idleMs: Long): String? = when {
        !enabled || !modelLoaded || !idle -> null
        lowMemory -> "Android reports low RAM"
        thermal >= 4 -> "device temperature is critical"
        idleMs >= IDLE_RELEASE_MS -> "model unused for five minutes"
        else -> null
    }

    fun pauseReason(lowMemory: Boolean, thermal: Int): String? = when {
        lowMemory -> "Android reports low RAM. Free memory and retry."
        thermal >= 4 -> "Phone temperature is critical. Let it cool before retrying."
        else -> null
    }

    fun checkReady(lowMemory: Boolean, thermal: Int) {
        val reason = pauseReason(lowMemory, thermal)
        check(reason == null) { reason.orEmpty() }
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
