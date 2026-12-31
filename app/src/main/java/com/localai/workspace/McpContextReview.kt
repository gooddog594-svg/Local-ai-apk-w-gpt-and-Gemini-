package com.localai.workspace

import org.json.JSONObject
import org.json.JSONTokener

/** An immutable user-visible snapshot of a catalog item and the exact context request. */
internal data class McpContextReview private constructor(
    val endpoint: String,
    val kind: String,
    val identity: String,
    val catalogIdentity: String,
    val metadataJson: String,
    val requestJson: String
) {
    companion object {
        fun prepare(endpoint: String, kind: String, metadata: JSONObject, arguments: String = "{}"): McpContextReview {
            val metadataJson = metadata.toString()
            require(metadataJson.toByteArray(Charsets.UTF_8).size <= 16384) { "Catalog item too large" }
            val identity: String
            val request: JSONObject
            when (kind) {
                "resources" -> {
                    identity = metadata.get("uri") as String
                    request = McpProtocol.readResource(40, identity)
                }
                "resourceTemplates" -> {
                    val template = metadata.get("uriTemplate") as String
                    identity = McpResourceTemplate.expand(template, arguments)
                    request = McpProtocol.readResource(40, identity)
                }
                "prompts" -> {
                    identity = metadata.get("name") as String
                    require(arguments.toByteArray(Charsets.UTF_8).size <= 8192)
                    val tokener = JSONTokener(arguments)
                    val values = tokener.nextValue() as? JSONObject ?: error("Arguments must be an object")
                    require(tokener.nextClean() == '\u0000')
                    val declared = metadata.optJSONArray("arguments")
                    require((declared?.length() ?: 0) <= 32)
                    val names = mutableSetOf<String>()
                    if (declared != null) for (i in 0 until declared.length()) {
                        val arg = declared.getJSONObject(i)
                        val name = arg.get("name") as String
                        require(name.isNotBlank() && name.length <= 128 && names.add(name))
                        if (arg.optBoolean("required")) require(values.has(name)) { "Required prompt argument missing" }
                    }
                    val keys = values.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        require(key in names && values.get(key) is String) { "Unknown or non-text prompt argument" }
                    }
                    request = McpProtocol.getPrompt(40, identity, values)
                }
                else -> error("Unsupported context catalog")
            }
            val catalogIdentity = if (kind == "resourceTemplates") metadata.getString("uriTemplate") else identity
            return McpContextReview(endpoint, kind, identity, catalogIdentity, metadataJson, request.toString())
        }
    }

    fun preview(): String = JSONObject().put("endpoint", endpoint)
        .put("metadata", JSONObject(metadataJson)).put("request", JSONObject(requestJson)).toString(2)

    fun checkCatalog(catalog: JSONObject) {
        require(!catalog.has("nextCursor")) { "Complete catalog required" }
        val entries = catalog.getJSONArray(kind)
        val field = when (kind) {
            "resources" -> "uri"
            "resourceTemplates" -> "uriTemplate"
            else -> "name"
        }
        val matches = (0 until entries.length()).map { entries.getJSONObject(it) }
            .filter { it.optString(field) == catalogIdentity }
        require(matches.size == 1 && matches.single().toString() == metadataJson) { "Catalog item changed; review again" }
    }
}
