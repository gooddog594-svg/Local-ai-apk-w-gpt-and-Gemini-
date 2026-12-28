package com.localai.workspace

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/** Read-only discovery. No credentials, redirects, or tool execution. */
internal class McpDiscovery(endpoint: String) {
    private val url = URL(endpoint).also {
        require(it.protocol == "https" && it.host.isNotBlank())
        require(it.userInfo == null && it.ref == null && it.query == null)
    }
    private var session: String? = null
    private var version: String? = null

    private fun post(body: JSONObject, notification: Boolean = false): String {
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json, text/event-stream")
            session?.let { connection.setRequestProperty("Mcp-Session-Id", it) }
            version?.let { connection.setRequestProperty("MCP-Protocol-Version", it) }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (notification) {
                require(code == 202 || code == 204) { "MCP notification rejected" }
                return ""
            }
            require(code == 200) { "MCP HTTP status $code" }
            require(connection.contentType?.substringBefore(';')?.trim()?.equals("application/json", true) == true) {
                "Only JSON MCP responses are supported; streaming is not implemented"
            }
            connection.getHeaderField("Mcp-Session-Id")?.let {
                require(it.length in 1..256 && it.all { ch -> ch.code in 33..126 })
                require(session == null || session == it)
                session = it
            }
            return connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(output.size() + n <= 1024 * 1024) { "MCP response too large" }
                    output.write(buffer, 0, n)
                }
                Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
            }
        } finally { connection.disconnect() }
    }

    /** Returns the first page only; callers must display it as untrusted metadata. */
    fun discover(): JSONObject {
        session = null
        version = null
        val initialized = McpProtocol.result(post(McpProtocol.initialize(1)), 1)
        require(initialized.getString("protocolVersion") == "2025-03-26") { "Unsupported MCP protocol version" }
        version = "2025-03-26"
        require(initialized.getJSONObject("capabilities").has("tools")) { "Server does not advertise tools" }
        post(McpProtocol.initialized(), notification = true)
        val result = McpProtocol.result(post(McpProtocol.listTools(2)), 2)
        require(result.getJSONArray("tools").length() <= 256) { "Too many tools in response" }
        return result
    }
}
