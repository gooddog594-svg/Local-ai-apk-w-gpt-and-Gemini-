package com.localai.workspace

import java.io.ByteArrayInputStream
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RestJsonPluginTest {
    private val endpoint = "https://example.invalid/data"
    private fun manifest(address: String = endpoint) = JSONObject()
        .put("schemaVersion", 1).put("id", "example.rest").put("displayName", "Example")
        .put("version", "1.0.0").put("permissions", org.json.JSONArray(listOf("NETWORK")))
        .put("restEndpoint", address)

    private class FakeConnection(url: URL, private val code: Int = 200,
        private val media: String = "application/json", private val body: String = """{"value":1}""") : HttpsURLConnection(url) {
        var closed = false
        var read = false
        override fun getResponseCode(): Int = code
        override fun getContentType(): String = media
        override fun getInputStream(): java.io.InputStream {
            read = true
            return ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        }
        override fun connect() {}
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getCipherSuite() = "test"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }

    @Test fun manifestIsFixedNetworkOnlyAndRejectsExecutableFields() {
        val plugin = PluginManifest.parse(manifest().toString())
        assertEquals(endpoint, plugin.restEndpoint)
        assertFalse(PluginGrant(emptySet()).permits(plugin.descriptor))
        for (address in listOf("http://example.invalid", "https://u:p@example.invalid/a", "$endpoint?q=secret", "$endpoint#x", "https://example.invalid:99999/a")) {
            assertTrue(runCatching { PluginManifest.parse(manifest(address).toString()) }.isFailure)
        }
        for (raw in listOf(manifest().put("method", "POST"), manifest().put("token", "secret"),
            manifest().put("mcpEndpoint", endpoint), manifest().put("permissions", org.json.JSONArray()))) {
            assertTrue(runCatching { PluginManifest.parse(raw.toString()) }.isFailure)
        }
    }

    @Test fun approvedGetUsesFixedDestinationNoRedirectsAndCloses() {
        val fake = FakeConnection(URL(endpoint))
        val result = RestJsonPlugin.fetch(endpoint, true, open = {
            assertEquals(endpoint, it.toString())
            fake
        }) { null }
        assertEquals("GET", fake.requestMethod)
        assertFalse(fake.instanceFollowRedirects)
        assertFalse(fake.doOutput)
        assertNull(fake.getRequestProperty("Authorization"))
        assertTrue(fake.closed)
        assertTrue(result.preview.contains("value"))
        assertTrue(result.chatDraft().contains("untrusted"))
    }

    @Test fun rejectsOfflineRedirectAndNonJsonBeforeReading() {
        var opened = false
        assertTrue(runCatching { RestJsonPlugin.fetch(endpoint, false, open = { opened = true; error("must not connect") }) { null } }.isFailure)
        assertFalse(opened)
        assertTrue(runCatching { RestJsonPlugin.fetch(endpoint, true, open = { opened = true; error("must not connect") }) { "Low memory" } }.isFailure)
        assertFalse(opened)
        for (fake in listOf(FakeConnection(URL(endpoint), code = 302), FakeConnection(URL(endpoint), media = "text/html"))) {
            assertTrue(runCatching { RestJsonPlugin.fetch(endpoint, true, open = { fake }) { null } }.isFailure)
            assertFalse(fake.read)
            assertTrue(fake.closed)
        }
    }

    @Test fun boundsResponseAndParserDepthAndHonorsResourcePause() {
        fun read(raw: String, pause: () -> String? = { null }) =
            RestJsonPlugin.readResponse(endpoint, ByteArrayInputStream(raw.toByteArray()),
                PluginSessionBudget(pause, RestJsonPlugin.RESPONSE_LIMIT))
        val output = read("""{"value":"${"x".repeat(9000)}"}""")
        assertEquals(RestJsonPlugin.PREVIEW_LIMIT, output.preview.length)
        assertTrue(output.shortened)
        for (raw in listOf("[".repeat(33) + "0" + "]".repeat(33), "{} {}", "x".repeat(RestJsonPlugin.RESPONSE_LIMIT + 1))) {
            assertTrue(runCatching { read(raw) }.isFailure)
        }
        assertTrue(runCatching { read("{}", { "Low memory" }) }.exceptionOrNull() is PluginResourceStop)
    }
}
