package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CompatibleCloudProviderTest {
    @Test fun endpointRequiresExactHttpsDestination() {
        val good = "https://server.example/v1/chat/completions"
        assertEquals(good, CompatibleEndpoint.validate(good))
        listOf("http://server.example/v1/chat/completions", "https://user@server.example/v1/chat/completions",
            "$good?key=secret", "$good#fragment", "https://server.example/v1/../chat/completions",
            "https://server.example/v1//chat/completions", "https://server.example/v1", "https://server.example:99999/v1/chat/completions"
        ).forEach { endpoint -> assertTrue(endpoint, runCatching { CompatibleEndpoint.validate(endpoint) }.isFailure) }
    }

    @Test fun modelAndTextOnlyRequest() {
        val model = "vendor/example-1"
        val request = CloudRequest(model, listOf(InferenceMessage(InferenceMessage.Role.USER, "Hello")))
        val body = CompatibleEndpoint.body(request)
        assertEquals(model, body.getString("model"))
        assertEquals("user", body.getJSONArray("messages").getJSONObject(0).getString("role"))
        assertFalse(body.getBoolean("stream"))
        assertTrue(runCatching { CompatibleEndpoint.validateModel("bad model") }.isFailure)
        assertTrue(runCatching { CompatibleEndpoint.body(request.copy(attachments = listOf(ChatAttachment("x", "text/plain", "/x")))) }.isFailure)
    }

    @Test fun responseMustHaveText() {
        assertEquals("Hello", CompatibleEndpoint.response(JSONObject("""{"choices":[{"message":{"content":"Hello"}}]}""")))
        assertTrue(runCatching { CompatibleEndpoint.response(JSONObject("{}")) }.isFailure)
        assertTrue(runCatching { CompatibleEndpoint.response(JSONObject("""{"choices":[{"message":{"content":null}}]}""")) }.isFailure)
    }
}
