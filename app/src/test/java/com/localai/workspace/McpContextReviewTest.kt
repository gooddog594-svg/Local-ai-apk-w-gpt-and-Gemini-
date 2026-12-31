package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class McpContextReviewTest {
    private val endpoint = "https://example.invalid/mcp"
    private fun resource() = JSONObject().put("name", "Example").put("uri", "test://example")
    private fun prompt() = JSONObject().put("name", "summarize")
        .put("arguments", JSONArray().put(JSONObject().put("name", "topic").put("required", true)))
    private fun reply(request: JSONObject, result: JSONObject) = JSONObject().put("jsonrpc", "2.0")
        .put("id", request.getInt("id")).put("result", result).toString()

    @Test fun promptArgumentsMustBeDeclaredStrings() {
        assertTrue(runCatching { McpContextReview.prepare(endpoint, "prompts", prompt(), "{}") }.isFailure)
        assertTrue(runCatching { McpContextReview.prepare(endpoint, "prompts", prompt(), """{"topic":3}""") }.isFailure)
        assertTrue(runCatching { McpContextReview.prepare(endpoint, "prompts", prompt(), """{"topic":"safe","unknown":"x"}""") }.isFailure)
        val review = McpContextReview.prepare(endpoint, "prompts", prompt(), """{"topic":"trees"}""")
        val request = JSONObject(review.requestJson)
        assertEquals("prompts/get", request.getString("method"))
        assertEquals("trees", request.getJSONObject("params").getJSONObject("arguments").getString("topic"))
    }

    @Test fun resourceReadMatchesOnlyReviewedUri() {
        val review = McpContextReview.prepare(endpoint, "resources", resource())
        val result = JSONObject().put("contents", JSONArray()
            .put(JSONObject().put("uri", "test://example").put("text", "approved text"))
            .put(JSONObject().put("uri", "test://other").put("text", "unexpected text"))
            .put(JSONObject().put("uri", "test://example").put("blob", "binary")))
        val parsed = McpContextResult.parse(review, result)
        assertTrue(parsed.text.contains("approved text"))
        assertTrue(parsed.omitted)
        assertFalse(parsed.chatDraft().contains("unexpected text"))
        assertFalse(parsed.chatDraft().contains("binary"))
    }

    @Test fun promptOutputIsBoundedAndUntrusted() {
        val review = McpContextReview.prepare(endpoint, "prompts", prompt(), """{"topic":"trees"}""")
        val message = JSONObject().put("role", "user").put("content",
            JSONObject().put("type", "text").put("text", "x".repeat(9000)))
        val output = McpContextResult.parse(review, JSONObject().put("messages", JSONArray().put(message)))
        assertEquals(8192, output.text.length)
        assertTrue(output.omitted)
        assertTrue(output.chatDraft().contains("untrusted"))
    }

    @Test fun fetchResourceRelistsBeforeReading() {
        val methods = mutableListOf<String>()
        val client = McpDiscovery(endpoint, testExchange = { request, _ ->
            val method = request.getString("method")
            methods.add(method)
            when (method) {
                "initialize" -> reply(request, JSONObject().put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject().put("resources", JSONObject())))
                "notifications/initialized" -> ""
                "resources/list" -> reply(request, JSONObject().put("resources", JSONArray().put(resource())))
                "resources/read" -> {
                    assertEquals("test://example", request.getJSONObject("params").getString("uri"))
                    reply(request, JSONObject().put("contents", JSONArray()
                        .put(JSONObject().put("uri", "test://example").put("text", "test"))))
                }
                else -> error("Unexpected method")
            }
        })
        val output = client.fetchReviewedContext(McpContextReview.prepare(endpoint, "resources", resource()))
        assertEquals("test", output.text.trim())
        assertEquals(listOf("initialize", "notifications/initialized", "resources/list", "resources/read"), methods)
    }

    @Test fun changedOrAmbiguousCatalogRejectsReview() {
        val review = McpContextReview.prepare(endpoint, "resources", resource())
        val changed = resource().put("description", "new description")
        assertTrue(runCatching { review.checkCatalog(JSONObject().put("resources", JSONArray().put(changed))) }.isFailure)
        assertTrue(runCatching { review.checkCatalog(JSONObject().put("resources", JSONArray().put(resource()).put(resource()))) }.isFailure)
        assertTrue(runCatching { review.checkCatalog(JSONObject().put("resources", JSONArray().put(resource())).put("nextCursor", "more")) }.isFailure)
    }

    private fun template() = JSONObject().put("name", "Document").put("uriTemplate", "test://example/docs/{id}")

    @Test fun templateExpansionRequiresExactSafeSegments() {
        val template = "test://example/docs/{id}/{id}"
        assertEquals("test://example/docs/read-me/read-me", McpResourceTemplate.expand(template, """{"id":"read-me"}"""))
        for (args in listOf("{}", """{"id":4}""", """{"id":".."}""", """{"id":"a/b"}""",
            """{"id":"%2F"}""", """{"id":"a?b"}""", """{"id":"x","extra":"y"}""", """{"id":"x"} trailing""")) {
            assertTrue(args, runCatching { McpResourceTemplate.expand(template, args) }.isFailure)
        }
        for (unsupported in listOf("test://{id}/docs", "test://example/docs/{+id}", "test://example/{id}?x=x",
            "test://example/doc-{id}", "test://example/{id}#fragment")) {
            assertTrue(unsupported, runCatching { McpResourceTemplate.expand(unsupported, """{"id":"x"}""") }.isFailure)
        }
    }

    @Test fun templateReviewRelistsThenReadsOnlyExpandedUri() {
        val methods = mutableListOf<String>()
        val review = McpContextReview.prepare(endpoint, "resourceTemplates", template(), """{"id":"read-me"}""")
        val client = McpDiscovery(endpoint, testExchange = { request, _ ->
            val method = request.getString("method")
            methods.add(method)
            when (method) {
                "initialize" -> reply(request, JSONObject().put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject().put("resources", JSONObject())))
                "notifications/initialized" -> ""
                "resources/templates/list" -> reply(request, JSONObject().put("resourceTemplates", JSONArray().put(template())))
                "resources/read" -> {
                    assertEquals("test://example/docs/read-me", request.getJSONObject("params").getString("uri"))
                    reply(request, JSONObject().put("contents", JSONArray()
                        .put(JSONObject().put("uri", review.identity).put("text", "selected"))
                        .put(JSONObject().put("uri", "test://example/docs/other").put("text", "unexpected"))))
                }
                else -> error("Unexpected method")
            }
        })
        val output = client.fetchReviewedContext(review)
        assertEquals("selected", output.text.trim())
        assertTrue(output.omitted)
        assertEquals(listOf("initialize", "notifications/initialized", "resources/templates/list", "resources/read"), methods)
        assertTrue(runCatching { review.checkCatalog(JSONObject().put("resourceTemplates",
            JSONArray().put(template().put("description", "Changed")))) }.isFailure)
        assertTrue(runCatching { review.checkCatalog(JSONObject().put("resourceTemplates",
            JSONArray().put(template()).put(template()))) }.isFailure)
    }
}
