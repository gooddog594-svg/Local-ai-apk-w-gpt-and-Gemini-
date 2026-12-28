package com.localai.workspace

import org.json.JSONObject

/** Protocol codec only; network connections and tool execution are not enabled. */
internal object McpProtocol {
    fun initialize(id: Int): JSONObject = request(id, "initialize", JSONObject()
        .put("protocolVersion", "2025-03-26")
        .put("capabilities", JSONObject())
        .put("clientInfo", JSONObject().put("name", "Local AI").put("version", "0.1")))

    fun initialized(): JSONObject = JSONObject().put("jsonrpc", "2.0")
        .put("method", "notifications/initialized")

    fun listTools(id: Int, cursor: String? = null): JSONObject = list(id, "tools/list", cursor)

    fun listResources(id: Int, cursor: String? = null): JSONObject = list(id, "resources/list", cursor)

    fun listResourceTemplates(id: Int, cursor: String? = null): JSONObject = list(id, "resources/templates/list", cursor)

    fun listPrompts(id: Int, cursor: String? = null): JSONObject = list(id, "prompts/list", cursor)

    private fun list(id: Int, method: String, cursor: String?): JSONObject {
        require(cursor == null || cursor.length <= 4096)
        val params = JSONObject()
        if (cursor != null) params.put("cursor", cursor)
        return request(id, method, params)
    }

    fun readResource(id: Int, uri: String): JSONObject {
        require(uri.isNotBlank() && uri.length <= 4096 && uri.none { it.isISOControl() })
        return request(id, "resources/read", JSONObject().put("uri", uri))
    }

    fun getPrompt(id: Int, name: String, arguments: JSONObject): JSONObject {
        require(name.isNotBlank() && name.length <= 128 && name.none { it.isISOControl() })
        require(arguments.toString().toByteArray(Charsets.UTF_8).size <= 8192)
        return request(id, "prompts/get", JSONObject().put("name", name).put("arguments", arguments))
    }

    /** Constructs a request only. The caller must obtain approval before sending it. */
    fun callTool(id: Int, name: String, arguments: JSONObject): JSONObject {
        require(name.isNotBlank() && name.length <= 128 && name.none { it.isISOControl() }) { "Invalid MCP tool name" }
        require(arguments.toString().toByteArray(Charsets.UTF_8).size <= 64 * 1024) { "MCP arguments too large" }
        return request(id, "tools/call", JSONObject().put("name", name).put("arguments", arguments))
    }

    private fun request(id: Int, method: String, params: JSONObject): JSONObject {
        require(id > 0)
        return JSONObject().put("jsonrpc", "2.0").put("id", id)
            .put("method", method).put("params", params)
    }

    fun result(raw: String, expectedId: Int): JSONObject {
        require(raw.toByteArray(Charsets.UTF_8).size <= 1024 * 1024) { "MCP response too large" }
        val response = JSONObject(raw)
        require(response.getString("jsonrpc") == "2.0")
        require(response.get("id") == expectedId) { "MCP response ID mismatch" }
        require(!response.has("error")) { "MCP server returned an error" }
        return response.getJSONObject("result")
    }
}
