package com.localai.workspace

import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONArray
import org.json.JSONObject

/** Explicitly configured text-only HTTPS endpoint; compatible servers may not implement every API. */
internal object CompatibleEndpoint {
    fun validate(value: String): String {
        require(value.length in 1..2048)
        val uri = URI(value.trim())
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
            uri.rawQuery == null && uri.rawFragment == null && (uri.port == -1 || uri.port in 1..65535)) {
            "Enter an HTTPS endpoint without credentials, query or fragment"
        }
        val path = uri.rawPath.orEmpty()
        require(path.matches(Regex("/[A-Za-z0-9._/-]+")) && path.endsWith("/chat/completions") &&
            path.split('/').drop(1).none { it.isBlank() || it == "." || it == ".." }) {
            "Enter the exact HTTPS chat/completions endpoint"
        }
        return uri.toASCIIString()
    }

    fun validateModel(model: String) {
        require(model.matches(Regex("[A-Za-z0-9._:/-]{1,200}"))) { "Invalid model identifier" }
    }

    fun body(request: CloudRequest): JSONObject {
        validateModel(request.model)
        require(request.attachments.isEmpty()) { "Compatible API is text-only" }
        require(request.messages.size <= 256)
        val messages = JSONArray()
        request.messages.forEach { message ->
            messages.put(JSONObject().put("role", message.role.name.lowercase(java.util.Locale.ROOT)).put("content", message.content))
        }
        return JSONObject().put("model", request.model).put("messages", messages).put("stream", false)
    }

    fun response(json: JSONObject): String {
        val answer = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?.optString("content").orEmpty()
        require(answer.isNotBlank() && answer != "null") { "Compatible server returned no text response" }
        return answer
    }
}

internal class CompatibleCloudProvider(private val endpoint: String, private val token: String?) {
    suspend fun generate(request: CloudRequest): String = runInterruptible(Dispatchers.IO) {
        val target = CompatibleEndpoint.validate(endpoint)
        require(token == null || token.length <= 8192 && token.all { it.code in 33..126 }) { "Invalid access token" }
        val bytes = CompatibleEndpoint.body(request).toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= 2 * 1024 * 1024) { "Compatible API request exceeds 2 MiB" }
        val connection = URI(target).toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            if (!token.isNullOrBlank()) connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            check(status in 200..299) { "Compatible server returned HTTP $status" }
            val text = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException("Compatible request cancelled")
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= 4 * 1024 * 1024) { "Compatible response too large" }
                    out.write(buffer, 0, n)
                }
                Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString()
            }
            CompatibleEndpoint.response(JSONObject(text))
        } finally { connection.disconnect() }
    }
}
