package com.localai.workspace

import org.json.JSONObject

/** Metadata only: importing a manifest never executes code or grants permissions. */
internal data class PluginManifest(val descriptor: PluginDescriptor, val version: String, val description: String) {
    companion object {
        fun parse(raw: String): PluginManifest {
            require(raw.toByteArray(Charsets.UTF_8).size <= 16384) { "Plugin manifest exceeds 16 KiB" }
            val json = JSONObject(raw)
            require(json.getInt("schemaVersion") == 1) { "Unsupported plugin manifest schema" }
            val id = json.getString("id")
            val name = json.getString("displayName")
            val version = json.getString("version")
            val description = json.optString("description")
            require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}"))) { "Invalid plugin ID" }
            require(name.isNotBlank() && name.length <= 100 && name.none { it.isISOControl() })
            require(version.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+(?:-[a-zA-Z0-9.-]+)?")) && version.length <= 64)
            require(description.length <= 2000)
            val array = json.getJSONArray("permissions")
            require(array.length() <= PluginPermission.entries.size)
            val permissions = (0 until array.length()).map { PluginPermission.valueOf(array.getString(it)) }
            require(permissions.distinct().size == permissions.size) { "Duplicate plugin permissions" }
            return PluginManifest(PluginDescriptor(id, name, permissions.toSet()), version, description)
        }
    }
}
