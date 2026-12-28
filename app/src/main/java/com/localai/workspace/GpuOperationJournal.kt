package com.localai.workspace

import android.content.Context

/** A durable marker around risky GPU calls. A process death may leave the marker.
 * This is an interrupted-operation signal, not a diagnosis of the cause of death.
 */
internal class GpuOperationJournal(private val store: Store) {
    interface Store {
        fun pending(): Boolean
        fun mark(pending: Boolean): Boolean
        fun disableGpuAndClear(): Boolean
    }

    private var active = 0
    private var checkedStartup = false

    @Synchronized
    fun recoverOnStartup(): Boolean {
        if (checkedStartup) return false
        checkedStartup = true
        if (active != 0 || !store.pending()) return false
        // Both preference and marker change in one durable transaction.
        return store.disableGpuAndClear()
    }

    private @Synchronized fun begin() {
        if (active == 0) {
            check(!store.pending()) { "Previous GPU operation was interrupted; restart before retrying" }
            check(store.mark(true)) { "Could not save GPU recovery marker" }
        }
        active++
    }

    private @Synchronized fun end() {
        check(active > 0)
        active--
        // If clearing fails, leave the durable marker conservatively. Never
        // mask the original inference exception or retry after uncertain state.
        if (active == 0) store.mark(false)
    }

    fun <T> run(operation: () -> T): T {
        begin()
        try { return operation() } finally { end() }
    }
}

internal object AndroidGpuJournal {
    @Volatile private var instance: GpuOperationJournal? = null

    @Synchronized fun get(context: Context): GpuOperationJournal {
        instance?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences("workspace", Context.MODE_PRIVATE)
        return GpuOperationJournal(object : GpuOperationJournal.Store {
            override fun pending() = prefs.getBoolean("gpu_operation_pending", false)
            override fun mark(pending: Boolean) = prefs.edit().putBoolean("gpu_operation_pending", pending).commit()
            override fun disableGpuAndClear() = prefs.edit()
                .putBoolean("experimental_vulkan", false)
                .remove("gpu_operation_pending").commit()
        }).also { instance = it }
    }
}
