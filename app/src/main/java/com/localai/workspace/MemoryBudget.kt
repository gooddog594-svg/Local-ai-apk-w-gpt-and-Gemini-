package com.localai.workspace

import android.app.ActivityManager
import android.content.Context

data class MemoryBudget(val availableBytes: Long, val reserveBytes: Long, val lowMemory: Boolean) {
    val usableBytes: Long get() = (availableBytes - reserveBytes).coerceAtLeast(0)
    fun fits(estimatedPeakBytes: Long): Boolean =
        !lowMemory && estimatedPeakBytes > 0 && estimatedPeakBytes <= usableBytes
}

object MemoryMonitor {
    fun snapshot(context: Context): MemoryBudget {
        val manager = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return MemoryBudget(info.availMem, maxOf(info.threshold, 768L * 1024 * 1024), info.lowMemory)
    }
    // Conservative estimate only: actual peak depends on backend and architecture.
    fun estimatePeak(modelBytes: Long, runtimeBytes: Long, kvBytes: Long): Long {
        require(modelBytes >= 0 && runtimeBytes >= 0 && kvBytes >= 0)
        return Math.addExact(Math.addExact(modelBytes, runtimeBytes), kvBytes)
    }
}
