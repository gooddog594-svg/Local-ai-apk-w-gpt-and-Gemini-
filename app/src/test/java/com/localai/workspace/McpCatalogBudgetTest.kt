package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class McpCatalogBudgetTest {
    @Test fun largeOptionalCatalogIsSkippedButToolsRemain() {
        fun tools(name: String) = JSONArray().put(JSONObject().put("name", name).put("description", "x".repeat(700_000)))
        val resources = JSONArray().put(JSONObject().put("uri", "urn:test").put("description", "y".repeat(800_000)))
        val client = McpDiscovery("https://example.org/mcp", testExchange = { body, notification ->
            if (notification) "" else {
                val result = when (body.getString("method")) {
                    "initialize" -> JSONObject().put("protocolVersion", "2025-03-26")
                        .put("capabilities", JSONObject().put("tools", JSONObject()).put("resources", JSONObject()))
                    "tools/list" -> if (body.getJSONObject("params").has("cursor")) JSONObject().put("tools", tools("second")) else JSONObject().put("tools", tools("first")).put("nextCursor", "next")
                    "resources/list" -> JSONObject().put("resources", resources)
                    "resources/templates/list" -> JSONObject().put("resourceTemplates", JSONArray())
                    else -> error("Unexpected request")
                }
                JSONObject().put("jsonrpc", "2.0").put("id", body.getInt("id")).put("result", result).toString()
            }
        })
        val catalog = client.discover()
        assertEquals(2, catalog.getJSONArray("tools").length())
        assertFalse(catalog.has("resources"))
        assertTrue(catalog.getJSONArray("catalogWarnings").toString().contains("resources"))
        assertTrue(catalog.toString().toByteArray(Charsets.UTF_8).size < 2 * 1024 * 1024)
    }
}
