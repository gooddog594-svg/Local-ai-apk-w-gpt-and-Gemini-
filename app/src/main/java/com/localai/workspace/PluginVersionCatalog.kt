package com.localai.workspace

/** The previous manifest is a local recovery copy, never an executable or permission grant. */
internal data class StoredPluginVersion(val activeRaw: String, val previousRaw: String?) {
    val active = PluginManifest.parse(activeRaw)
    val previous = previousRaw?.let { PluginManifest.parse(it) }
    init { require(previous == null || previous.descriptor.id == active.descriptor.id) }
}

internal object PluginVersionCatalog {
    private const val PREFIX = "previous:"
    private const val MAX_ACTIVE = 32

    fun read(values: Map<String, *>): List<StoredPluginVersion> {
        val activeKeys = values.keys.filterNot { it.startsWith(PREFIX) }
        require(activeKeys.size <= MAX_ACTIVE)
        require(values.keys.filter { it.startsWith(PREFIX) }.all { it.removePrefix(PREFIX) in activeKeys })
        return activeKeys.map { id ->
            val record = StoredPluginVersion(values[id] as String, values[PREFIX + id]?.let { it as String })
            require(record.active.descriptor.id == id)
            record
        }.sortedBy { it.active.descriptor.displayName }
    }

    /** Return only keys that must change in one atomic preferences edit. */
    fun replace(records: List<StoredPluginVersion>, id: String, raw: String?): Map<String, String?> {
        require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}")))
        val current = records.singleOrNull { it.active.descriptor.id == id }
        if (raw == null) return mapOf(id to null, PREFIX + id to null)
        require(PluginManifest.parse(raw).descriptor.id == id)
        require(current != null || records.size < MAX_ACTIVE) { "Maximum 32 installed manifests" }
        if (current?.activeRaw == raw) return emptyMap()
        return mapOf(id to raw, PREFIX + id to current?.activeRaw)
    }

    /** Revalidate the exact two versions the user saw, rejecting a stale review. */
    fun swap(records: List<StoredPluginVersion>, reviewed: StoredPluginVersion): Map<String, String?> {
        val id = reviewed.active.descriptor.id
        val current = records.single { it.active.descriptor.id == id }
        check(current == reviewed) { "Saved plugin version changed; review again" }
        val previous = requireNotNull(current.previousRaw)
        return mapOf(id to previous, PREFIX + id to current.activeRaw)
    }
}
