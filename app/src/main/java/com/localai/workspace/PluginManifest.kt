package com.localai.workspace

import org.json.JSONObject

/** Importing metadata or a bounded declarative recipe never executes code or grants permissions. */
internal data class PluginManifest(val descriptor: PluginDescriptor, val version: String, val description: String, val offlineRecipe: OfflineToolRecipe? = null, val mcpEndpoint: String? = null, val restEndpoint: String? = null) {
    companion object {
        fun parse(raw: String): PluginManifest {
            require(raw.toByteArray(Charsets.UTF_8).size <= 16384) { "Plugin manifest exceeds 16 KiB" }
            var depth = 0
            var quoted = false
            var escaped = false
            for (ch in raw) {
                when {
                    escaped -> escaped = false
                    quoted && ch == '\\' -> escaped = true
                    ch == '"' -> quoted = !quoted
                    !quoted && (ch == '[' || ch == '{') -> require(++depth <= 32) { "Manifest nesting limit exceeded" }
                    !quoted && (ch == ']' || ch == '}') -> require(--depth >= 0)
                    !quoted && (ch == '\'' || ch == '/' || ch == '#') -> throw IllegalArgumentException("Use JSON syntax")
                }
            }
            require(!quoted && depth == 0 && '\u0000' !in raw)
            val tokens = org.json.JSONTokener(raw)
            val json = tokens.nextValue() as? JSONObject ?: throw IllegalArgumentException("Expected manifest object")
            require(tokens.nextClean() == '\u0000')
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
            val recipe = if (json.has("offlineRecipe")) {
                require(permissions.isEmpty()) { "Offline recipes cannot request permissions" }
                val allowed = setOf("schemaVersion", "id", "displayName", "version", "description", "permissions", "offlineRecipe")
                require(json.keys().asSequence().all { it in allowed }) { "Unknown recipe manifest field" }
                OfflineToolRecipe.parse(json.getJSONObject("offlineRecipe").toString())
            } else null
            val endpoint = if (json.has("mcpEndpoint")) {
                require(recipe == null && permissions == listOf(PluginPermission.NETWORK)) { "MCP configuration requires only NETWORK" }
                val allowed = setOf("schemaVersion", "id", "displayName", "version", "description", "permissions", "mcpEndpoint")
                require(json.keys().asSequence().all { it in allowed }) { "Unknown MCP manifest field" }
                val value = json.get("mcpEndpoint") as? String ?: error("Expected endpoint string")
                require(value.length in 1..2048 && value.none { it.isWhitespace() || it.isISOControl() })
                val uri = java.net.URI(value)
                require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
                    uri.rawQuery == null && uri.rawFragment == null && (uri.port == -1 || uri.port in 1..65535)) {
                    "Expected HTTPS endpoint without credentials, query or fragment"
                }
                value
            } else null
            val rest = if (json.has("restEndpoint")) {
                require(recipe == null && endpoint == null && permissions == listOf(PluginPermission.NETWORK)) {
                    "REST configuration requires only NETWORK"
                }
                val allowed = setOf("schemaVersion", "id", "displayName", "version", "description", "permissions", "restEndpoint")
                require(json.keys().asSequence().all { it in allowed }) { "Unknown REST manifest field" }
                RestJsonPlugin.validateEndpoint(json.get("restEndpoint") as? String ?: error("Expected endpoint string"))
            } else null
            return PluginManifest(PluginDescriptor(id, name, permissions.toSet()), version, description, recipe, endpoint, rest)
        }
    }
}
