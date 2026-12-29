package com.localai.workspace

/** Cooperative UI scheduling, not process isolation. */
internal object PluginWorkPolicy {
    fun idle(local: Boolean, remote: Boolean, importing: Boolean, saving: Boolean, history: Boolean): Boolean =
        !local && !remote && !importing && !saving && !history
}
