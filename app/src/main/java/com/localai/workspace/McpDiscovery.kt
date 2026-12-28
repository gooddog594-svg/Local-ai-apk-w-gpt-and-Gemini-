package com.localai.workspace

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/** Read-only discovery. Optional in-memory bearer authentication; no redirects or tool execution. */
internal class McpDiscovery(endpoint: String, private val bearerToken: String = "") {
    init { require(bearerToken.length <= 8192 && bearerToken.all { it.code in 33..126 }) }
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
            if (bearerToken.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $bearerToken")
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
            val media = connection.contentType?.substringBefore(';')?.trim()?.lowercase(java.util.Locale.ROOT)
            require(media == "application/json" || media == "text/event-stream") { "Unsupported MCP response type" }
            connection.getHeaderField("Mcp-Session-Id")?.let {
                require(it.length in 1..256 && it.all { ch -> ch.code in 33..126 })
                require(session == null || session == it)
                session = it
            }
            return connection.inputStream.use { input ->
                if (media == "text/event-stream") return@use readEventResponse(input, body.getInt("id"))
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

    /** Bounded SSE parsing, returning as soon as the matching JSON-RPC response arrives. */
    private fun readEventResponse(input: java.io.InputStream, id: Int): String {
        val stream = input.buffered()
        val line = java.io.ByteArrayOutputStream()
        val data = StringBuilder()
        var count = 0
        val deadline = android.os.SystemClock.elapsedRealtime() + 30000
        while (count < 1024 * 1024) {
            require(android.os.SystemClock.elapsedRealtime() < deadline) { "MCP stream deadline exceeded" }
            val byte = stream.read()
            if (byte < 0) break
            count++
            if (byte != 10) {
                line.write(byte)
                continue
            }
            val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(line.toByteArray())).toString().removeSuffix("\r")
            line.reset()
            if (text.isEmpty()) {
                if (data.isNotEmpty()) {
                    val raw = data.toString()
                    data.setLength(0)
                    val message = JSONObject(raw)
                    if (message.opt("id") == id && !message.has("method")) return raw
                }
            } else if (text.startsWith("data:")) {
                if (data.isNotEmpty()) data.append('\n')
                data.append(text.substring(5).removePrefix(" "))
            }
        }
        throw IllegalStateException("MCP stream ended without a matching response")
    }

    /** Review-only preparation: bind a proposal to a uniquely discovered tool schema. */
    fun prepareReview(proposal: McpAiProposal, discovered: JSONObject): JSONObject {
        val entries = discovered.getJSONArray("tools")
        val matches = (0 until entries.length()).map { entries.getJSONObject(it) }
            .filter { it.optString("name") == proposal.name }
        require(matches.size == 1) { "Tool is missing or ambiguous" }
        val schema = matches.single().getJSONObject("inputSchema")
        require(schema.toString().toByteArray(Charsets.UTF_8).size <= 16 * 1024)
        return JSONObject().put("endpoint", url.toExternalForm())
            .put("request", proposal.requestPreview(10))
            .put("inputSchema", schema)
    }

    /** Recheck reviewed metadata against a fresh session without executing any tool. */
    fun revalidateReview(proposal: McpAiProposal, reviewed: JSONObject): JSONObject {
        require(reviewed.getString("endpoint") == url.toExternalForm()) { "Server changed" }
        val current = prepareReview(proposal, discover())
        require(current.getJSONObject("request").toString() == reviewed.getJSONObject("request").toString()) { "Request changed" }
        require(current.getJSONObject("inputSchema").toString() == reviewed.getJSONObject("inputSchema").toString()) { "Tool schema changed; review again" }
        return current
    }

    /** Returns up to eight pages; callers must display it as untrusted metadata. */
    fun discover(): JSONObject {
        session = null
        version = null
        val initialized = McpProtocol.result(post(McpProtocol.initialize(1)), 1)
        require(initialized.getString("protocolVersion") == "2025-03-26") { "Unsupported MCP protocol version" }
        version = "2025-03-26"
        require(initialized.getJSONObject("capabilities").has("tools")) { "Server does not advertise tools" }
        post(McpProtocol.initialized(), notification = true)
        val tools = org.json.JSONArray()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        for (id in 2..9) {
            val page = McpProtocol.result(post(McpProtocol.listTools(id, cursor)), id)
            val entries = page.getJSONArray("tools")
            require(tools.length() + entries.length() <= 256) { "Too many tools in response" }
            for (i in 0 until entries.length()) tools.put(entries.getJSONObject(i))
            cursor = if (page.has("nextCursor") && !page.isNull("nextCursor")) page.getString("nextCursor") else null
            if (cursor == null) return JSONObject().put("tools", tools)
            require(cursor.length in 1..4096 && cursors.add(cursor)) { "Invalid or repeated MCP cursor" }
        }
        return JSONObject().put("tools", tools).put("nextCursor", cursor)
    }
}
