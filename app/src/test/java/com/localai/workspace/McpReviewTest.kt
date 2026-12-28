package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class McpReviewTest {
    private val endpoint = "https://example.invalid/mcp"
    private val proposal = McpAiProposal("echo", """{"message":"hello"}""")
    private fun tool(description: String = "Echo text"): JSONObject = JSONObject()
        .put("name", "echo").put("description", description)
        .put("inputSchema", JSONObject("""{"type":"object","properties":{"message":{"type":"string"}}}"""))
        .put("annotations", JSONObject("""{"readOnlyHint":true,"destructiveHint":false,"openWorldHint":false}"""))
    private fun catalog(t: JSONObject = tool()) = JSONObject().put("tools", JSONArray().put(t))
    private fun result(request: JSONObject, payload: JSONObject) = JSONObject()
        .put("jsonrpc", "2.0").put("id", request.getInt("id")).put("result", payload).toString()

    private fun fakeClient(t: JSONObject, methods: MutableList<String>): McpDiscovery =
        McpDiscovery(endpoint, testExchange = { request, notification ->
            val method = request.getString("method")
            methods.add(method)
            when (method) {
                "initialize" -> result(request, JSONObject()
                    .put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject().put("tools", JSONObject())))
                "notifications/initialized" -> {
                    assertTrue(notification)
                    ""
                }
                "tools/list" -> result(request, catalog(t))
                "tools/call" -> {
                    assertEquals(10, request.getInt("id"))
                    assertEquals("hello", request.getJSONObject("params").getJSONObject("arguments").getString("message"))
                    result(request, JSONObject().put("content", JSONArray()
                        .put(JSONObject().put("type", "text").put("text", "hello"))))
                }
                else -> error("Unexpected method")
            }
        })

    @Test fun reviewBindsEndpointRequestSchemaAndHints() {
        val client = McpDiscovery(endpoint)
        val reviewed = client.prepareReview(proposal, catalog())
        assertTrue(McpReview.isEligible(reviewed))
        assertTrue(McpReview.sameReview(reviewed, JSONObject(reviewed.toString(2))))
        assertFalse(McpReview.sameReview(reviewed, client.prepareReview(proposal, catalog(tool("Changed")))))
        assertFalse(McpReview.sameReview(reviewed, client.prepareReview(McpAiProposal("echo", "{}"), catalog())))
        assertFalse(McpReview.sameReview(reviewed, McpDiscovery("https://other.invalid/mcp").prepareReview(proposal, catalog())))
    }

    @Test fun rejectsUnknownOrNonBooleanHints() {
        val client = McpDiscovery(endpoint)
        val missing = tool().apply { remove("annotations") }
        assertFalse(McpReview.isEligible(client.prepareReview(proposal, catalog(missing))))
        for (key in listOf("readOnlyHint", "destructiveHint", "openWorldHint")) {
            val modified = tool()
            modified.getJSONObject("annotations").put(key, "false")
            assertFalse(McpReview.isEligible(client.prepareReview(proposal, catalog(modified))))
        }
        val openWorld = tool()
        openWorld.getJSONObject("annotations").put("openWorldHint", true)
        assertFalse(McpReview.isEligible(client.prepareReview(proposal, catalog(openWorld))))
    }

    @Test fun refusesIncompleteOrAmbiguousDiscovery() {
        val client = McpDiscovery(endpoint)
        assertTrue(runCatching { client.prepareReview(proposal, catalog().put("nextCursor", "more")) }.isFailure)
        val duplicate = JSONObject().put("tools", JSONArray().put(tool()).put(tool()))
        assertTrue(runCatching { client.prepareReview(proposal, duplicate) }.isFailure)
    }

    @Test fun reviewedCallRechecksThenReturnsTextExactlyOnce() {
        val methods = mutableListOf<String>()
        val client = fakeClient(tool(), methods)
        val reviewed = client.prepareReview(proposal, catalog())
        val response = client.executeReviewedReadOnly(proposal, reviewed)
        assertEquals("hello", response.text.trim())
        assertEquals(listOf("initialize", "notifications/initialized", "tools/list", "tools/call"), methods)
        assertTrue(response.chatDraft().contains("hello"))
    }

    @Test fun changedToolMetadataPreventsCall() {
        val methods = mutableListOf<String>()
        val client = fakeClient(tool("Changed"), methods)
        val reviewed = client.prepareReview(proposal, catalog())
        assertTrue(runCatching { client.executeReviewedReadOnly(proposal, reviewed) }.isFailure)
        assertFalse(methods.contains("tools/call"))
    }

    @Test fun ineligibleToolNeverContactsServer() {
        val methods = mutableListOf<String>()
        val client = fakeClient(tool(), methods)
        val modified = tool().apply { remove("annotations") }
        val reviewed = client.prepareReview(proposal, catalog(modified))
        assertTrue(runCatching { client.executeReviewedReadOnly(proposal, reviewed) }.isFailure)
        assertTrue(methods.isEmpty())
    }
}
