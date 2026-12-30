package com.localai.workspace

/** Cooperative UI scheduling, not process isolation. */
internal object PluginWorkPolicy {
    fun pause(resourceReason: String?, otherTask: Boolean): String? =
        resourceReason ?: if (otherTask) "Wait for the active task to finish." else null

    fun idle(local: Boolean, remote: Boolean, importing: Boolean, saving: Boolean, history: Boolean): Boolean =
        !local && !remote && !importing && !saving && !history
}
