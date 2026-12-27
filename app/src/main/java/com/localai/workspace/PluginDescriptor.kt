package com.localai.workspace

enum class PluginPermission {
    NETWORK, READ_ATTACHMENTS, READ_REPOSITORY, WRITE_REPOSITORY
}

data class PluginDescriptor(
    val id: String,
    val displayName: String,
    val permissions: Set<PluginPermission>
) {
    init {
        require(id.isNotBlank())
        require(displayName.isNotBlank())
    }
}

class PluginGrant(private val granted: Set<PluginPermission>) {
    fun permits(plugin: PluginDescriptor): Boolean =
        granted.containsAll(plugin.permissions)
}
