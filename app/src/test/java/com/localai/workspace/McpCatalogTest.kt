package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class McpCatalogTest {
    private fun response(request: JSONObject, payload: JSONObject) = JSONObject()
        .put("jsonrpc", "2.0").put("id", request.getInt("id"))
        .put("result", payload).toString()

    @Test fun resourceAndPromptOnlyServerCanBeDiscovered() {
        val methods = mutableListOf<String>()
        val client = McpDiscovery("https://example.invalid/mcp", testExchange = { req, _ ->
            val method = req.getString("method")
            methods.add(method)
            when (method) {
                "initialize" -> response(req, JSONObject().put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject().put("resources", JSONObject()).put("prompts", JSONObject())))
                "notifications/initialized" -> ""
                "resources/list" -> {
                    val cursor = req.getJSONObject("params").optString("cursor")
                    val payload = JSONObject().put("resources", JSONArray().put(JSONObject()
                        .put("name", if (cursor.isEmpty()) "First" else "Second").put("uri", "test://resource/$cursor")))
                    if (cursor.isEmpty()) payload.put("nextCursor", "next")
                    response(req, payload)
                }
                "resources/templates/list" -> response(req, JSONObject().put("resourceTemplates", JSONArray()
                    .put(JSONObject().put("name", "Template").put("uriTemplate", "test://resource/{id}"))))
                "prompts/list" -> response(req, JSONObject().put("prompts", JSONArray().put(JSONObject().put("name", "summarize"))))
                else -> error("Unexpected method")
            }
        })
        val discovered = client.discover()
        assertEquals(0, discovered.getJSONArray("tools").length())
        assertEquals(2, discovered.getJSONArray("resources").length())
        assertEquals(1, discovered.getJSONArray("resourceTemplates").length())
        assertEquals(1, discovered.getJSONArray("prompts").length())
        assertEquals(0, discovered.getJSONArray("catalogWarnings").length())
        assertFalse(methods.contains("tools/list"))
        assertEquals(2, methods.count { it == "resources/list" })
    }

    @Test fun optionalCatalogFailureDoesNotDiscardTools() {
        val client = McpDiscovery("https://example.invalid/mcp", testExchange = { req, _ ->
            when (req.getString("method")) {
                "initialize" -> response(req, JSONObject().put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject().put("tools", JSONObject()).put("prompts", JSONObject())))
                "notifications/initialized" -> ""
                "tools/list" -> response(req, JSONObject().put("tools", JSONArray().put(JSONObject().put("name", "echo"))))
                "prompts/list" -> response(req, JSONObject().put("prompts", JSONArray()).put("nextCursor", "repeat"))
                else -> error("Unexpected method")
            }
        })
        val discovered = client.discover()
        assertEquals(1, discovered.getJSONArray("tools").length())
        assertFalse(discovered.has("prompts"))
        assertEquals(1, discovered.getJSONArray("catalogWarnings").length())
    }

    @Test fun toolOnlyRefreshDoesNotFetchOtherCatalogs() {
        val client = McpDiscovery("https://example.invalid/mcp", testExchange = { req, _ ->
            when (req.getString("method")) {
                "initialize" -> response(req, JSONObject().put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject().put("tools", JSONObject()).put("resources", JSONObject()).put("prompts", JSONObject())))
                "notifications/initialized" -> ""
                "tools/list" -> response(req, JSONObject().put("tools", JSONArray()))
                else -> error("Unrelated catalog was requested")
            }
        })
        val discovered = client.discover(includeExtras = false)
        assertFalse(discovered.has("resources"))
        assertFalse(discovered.has("prompts"))
    }
}
