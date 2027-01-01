package com.localai.workspace

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import org.json.JSONArray

/** HTTPS discovery and explicitly reviewed read-only calls. No redirects or automatic retries. */
internal class McpDiscovery(
    endpoint: String,
    private val bearerToken: String = "",
    private val testExchange: ((JSONObject, Boolean) -> String)? = null
) {
    init { require(bearerToken.length <= 8192 && bearerToken.all { it.code in 33..126 }) }
    private val url = URL(endpoint).also {
        require(it.protocol == "https" && it.host.isNotBlank())
        require(it.userInfo == null && it.ref == null && it.query == null)
    }
    private var pause: () -> String? = { null }
    private var profile = McpResourceProfile.STANDARD
    private var budget = PluginSessionBudget(pause)
    var lastUsage: PluginSessionUsage? = null
        private set

    fun withResourceProfile(value: McpResourceProfile): McpDiscovery = apply { profile = value }

    fun withResourceMonitor(monitor: () -> String?): McpDiscovery = apply { pause = monitor }

    private var session: String? = null
    private var version: String? = null
    private var discoveryDeadline = Long.MAX_VALUE
    private var sessionDeadline = Long.MAX_VALUE

    private fun remainingTimeoutMillis(cap: Int): Int {
        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("MCP request interrupted")
        val remaining = discoveryDeadline - System.nanoTime()
        if (remaining <= 0) throw PluginResourceStop("MCP request deadline exceeded.")
        return (remaining / 1_000_000L).coerceIn(1L, cap.toLong()).toInt()
    }

    private fun post(body: JSONObject, notification: Boolean = false): String {
        budget.checkReady()
        remainingTimeoutMillis(15000)
        val payload = body.toString().toByteArray(Charsets.UTF_8)
        budget.beginPost(payload.size)
        testExchange?.let { exchange ->
            return exchange(body, notification).also { budget.account(it.toByteArray().size) }
        }
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = remainingTimeoutMillis(10000)
            connection.readTimeout = remainingTimeoutMillis(15000)
            connection.requestMethod = "POST"
            connection.doOutput = true
            if (bearerToken.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $bearerToken")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json, text/event-stream")
            session?.let { connection.setRequestProperty("Mcp-Session-Id", it) }
            version?.let { connection.setRequestProperty("MCP-Protocol-Version", it) }
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { budget.checkReady(); it.write(payload) }
            connection.readTimeout = remainingTimeoutMillis(15000)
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
            return budget.guard(connection.inputStream).use { input ->
                if (media == "text/event-stream") return@use McpSse.readResponse(input, body.getInt("id"), minOf(discoveryDeadline, System.nanoTime() + 30_000_000_000L))
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                val deadline = minOf(discoveryDeadline, System.nanoTime() + 30_000_000_000L)
                while (true) {
                    require(System.nanoTime() < deadline) { "MCP response deadline exceeded" }
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("MCP response interrupted")
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(output.size() + n <= 1024 * 1024) { "MCP response too large" }
                    output.write(buffer, 0, n)
                }
                Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
            }
        } finally { connection.disconnect() }
    }

    /** Review-only preparation: bind a proposal to a uniquely discovered tool schema. */
    fun prepareReview(proposal: McpAiProposal, discovered: JSONObject): JSONObject {
        val entries = discovered.getJSONArray("tools")
        val matches = (0 until entries.length()).map { entries.getJSONObject(it) }
            .filter { it.optString("name") == proposal.name }
        require(matches.size == 1) { "Tool is missing or ambiguous" }
        require(!discovered.has("nextCursor")) { "Complete discovery required for review" }
        val tool = matches.single()
        val schema = tool.getJSONObject("inputSchema")
        val annotations = tool.optJSONObject("annotations") ?: JSONObject()
        val description = tool.optString("description")
        require(annotations.toString().toByteArray(Charsets.UTF_8).size <= 4096)
        require(description.toByteArray(Charsets.UTF_8).size <= 8192)
        require(schema.toString().toByteArray(Charsets.UTF_8).size <= 16 * 1024)
        return JSONObject().put("endpoint", url.toExternalForm())
            .put("request", proposal.requestPreview(10))
            .put("inputSchema", JSONObject(schema.toString()))
            .put("description", description)
            .put("annotations", JSONObject(annotations.toString()))
    }

    /** Recheck reviewed metadata against a fresh session without executing any tool. */
    fun revalidateReview(proposal: McpAiProposal, reviewed: JSONObject): JSONObject {
        require(reviewed.getString("endpoint") == url.toExternalForm()) { "Server changed" }
        return checkReview(proposal, reviewed, discover(includeExtras = false))
    }

    private fun checkReview(proposal: McpAiProposal, reviewed: JSONObject, discovered: JSONObject): JSONObject {
        require(reviewed.getString("endpoint") == url.toExternalForm()) { "Server changed" }
        val current = prepareReview(proposal, discovered)
        require(McpReview.sameReview(reviewed, current)) { "Tool or request changed; review again" }
        return current
    }

    /** Only call after a fresh, explicit user confirmation of the exact review. */
    fun executeReviewedReadOnly(proposal: McpAiProposal, reviewed: JSONObject): McpToolResult {
        require(McpReview.isEligible(reviewed)) { "Tool does not meet read-only preview policy" }
        require(reviewed.getString("endpoint") == url.toExternalForm()) { "Server changed" }
        return withSession { capabilities ->
            val current = checkReview(proposal, reviewed, discoverInSession(capabilities, includeExtras = false))
            require(McpReview.isEligible(current))
            discoveryDeadline = minOf(sessionDeadline, System.nanoTime() + 30_000_000_000L)
            val response = McpProtocol.result(post(current.getJSONObject("request")), 10)
            McpToolResult.parse(proposal.name, response)
        }
    }

    /** Retrieve only the explicitly reviewed catalog item, after a fresh metadata check. */
    fun fetchReviewedContext(review: McpContextReview): McpContextResult {
        require(review.endpoint == url.toExternalForm()) { "Server changed" }
        return withSession { capabilities ->
            val catalog = when (review.kind) {
                "resources" -> {
                    require(capabilities.optJSONObject("resources") != null)
                    listCatalog("resources", 11, McpProtocol::listResources)
                }
                "resourceTemplates" -> {
                    require(capabilities.optJSONObject("resources") != null)
                    listCatalog("resourceTemplates", 19, McpProtocol::listResourceTemplates)
                }
                "prompts" -> {
                    require(capabilities.optJSONObject("prompts") != null)
                    listCatalog("prompts", 27, McpProtocol::listPrompts)
                }
                else -> error("Unsupported context catalog")
            }
            review.checkCatalog(catalog)
            discoveryDeadline = minOf(sessionDeadline, System.nanoTime() + 30_000_000_000L)
            val response = McpProtocol.result(post(JSONObject(review.requestJson)), 40)
            McpContextResult.parse(review, response)
        }
    }

    /** Release an assigned session even on failed discovery or review. Unsupported DELETE is harmless. */
    private fun closeSession() {
        val currentSession = session
        val currentVersion = version
        session = null
        version = null
        if (currentSession == null || testExchange != null) return
        var connection: HttpsURLConnection? = null
        try {
            val conn = url.openConnection() as HttpsURLConnection
            connection = conn
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            conn.requestMethod = "DELETE"
            conn.setRequestProperty("Mcp-Session-Id", currentSession)
            currentVersion?.let { conn.setRequestProperty("MCP-Protocol-Version", it) }
            if (bearerToken.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $bearerToken")
            // Best effort only: a server may decline client-initiated termination.
            conn.responseCode
        } catch (_: Exception) {
            // Do not replace the outcome of the original request or retry.
        } finally {
            connection?.disconnect()
        }
    }

    private fun <T> withSession(block: (JSONObject) -> T): T {
        try {
            return block(initializeSession())
        } finally {
            lastUsage = budget.usage()
            closeSession()
        }
    }

    private fun initializeSession(): JSONObject {
        budget = PluginSessionBudget(pause, profile.responseBytes, profile.requestBytes, profile.posts)
        lastUsage = null
        session = null
        version = null
        val now = System.nanoTime()
        sessionDeadline = now + profile.seconds * 1_000_000_000L
        discoveryDeadline = minOf(sessionDeadline, now + 45_000_000_000L)
        val initialized = McpProtocol.result(post(McpProtocol.initialize(1)), 1)
        require(initialized.getString("protocolVersion") == "2025-03-26") { "Unsupported MCP protocol version" }
        version = "2025-03-26"
        val capabilities = initialized.getJSONObject("capabilities")
        post(McpProtocol.initialized(), notification = true)
        return capabilities
    }

    /** Capability-aware discovery. Optional catalogs cannot invalidate an otherwise usable tool catalog. */
    fun discover(includeExtras: Boolean = true): JSONObject = withSession { capabilities ->
        discoverInSession(capabilities, includeExtras)
    }

    private fun discoverInSession(capabilities: JSONObject, includeExtras: Boolean): JSONObject {
        val output = JSONObject().put("tools", JSONArray())
        if (capabilities.optJSONObject("tools") != null) {
            val tools = listCatalog("tools", 2, McpProtocol::listTools)
            output.put("tools", tools.getJSONArray("tools"))
            if (tools.has("nextCursor")) output.put("nextCursor", tools.getString("nextCursor"))
        }
        if (includeExtras) {
            val warnings = JSONArray()
            fun optionalCatalog(key: String, firstId: Int, request: (Int, String?) -> JSONObject) {
                try {
                    val catalog = listCatalog(key, firstId, request)
                    output.put(key, catalog.getJSONArray(key))
                    if (catalog.has("nextCursor")) warnings.put("$key: additional pages not loaded")
                } catch (e: java.io.InterruptedIOException) {
                    if (Thread.currentThread().isInterrupted || e !is java.net.SocketTimeoutException) throw e
                    warnings.put("$key: listing timed out")
                } catch (_: Exception) {
                    warnings.put("$key: listing unavailable")
                }
            }
            if (capabilities.optJSONObject("resources") != null) {
                optionalCatalog("resources", 11, McpProtocol::listResources)
                optionalCatalog("resourceTemplates", 19, McpProtocol::listResourceTemplates)
            }
            if (capabilities.optJSONObject("prompts") != null) {
                optionalCatalog("prompts", 27, McpProtocol::listPrompts)
            }
            output.put("catalogWarnings", warnings)
        }
        return output
    }

    /** Each catalog is capped at eight pages, 256 entries and 2 MiB of serialized metadata. */
    private fun listCatalog(key: String, firstId: Int, request: (Int, String?) -> JSONObject): JSONObject {
        val entries = JSONArray()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        var bytes = 0
        for (id in firstId until firstId + 8) {
            val page = McpProtocol.result(post(request(id, cursor)), id)
            val items = page.getJSONArray(key)
            require(entries.length() + items.length() <= 256) { "Too many MCP entries" }
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                bytes += item.toString().toByteArray(Charsets.UTF_8).size
                require(bytes <= 2 * 1024 * 1024) { "MCP catalog too large" }
                entries.put(item)
            }
            cursor = if (page.has("nextCursor") && !page.isNull("nextCursor")) {
                page.get("nextCursor") as? String ?: throw IllegalArgumentException("Invalid MCP cursor")
            } else null
            if (cursor == null) return JSONObject().put(key, entries)
            require(cursor.length in 1..4096 && cursors.add(cursor)) { "Invalid or repeated MCP cursor" }
        }
        return JSONObject().put(key, entries).put("nextCursor", cursor)
    }
}
