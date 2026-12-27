package com.localai.workspace

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object CloudTransport {
    suspend fun post(provider: CloudProviderId, model: String, key: String, body: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            require(key.isNotBlank()) { "API key required" }
            require(model.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid model identifier" }
            val endpoint = when (provider) {
                CloudProviderId.OPENAI -> "https://api.openai.com/v1/chat/completions"
                CloudProviderId.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            }
            val connection = URL(endpoint).openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15000
                connection.readTimeout = 60000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                when (provider) {
                    CloudProviderId.OPENAI -> connection.setRequestProperty("Authorization", "Bearer $key")
                    CloudProviderId.GEMINI -> connection.setRequestProperty("x-goog-api-key", key)
                }
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                require(bytes.size <= 5 * 1024 * 1024) { "Request too large" }
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
                val status = connection.responseCode
                check(status in 200..299) { "Provider returned HTTP $status" }
                val result = connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        check(out.size() + n <= 4 * 1024 * 1024) { "Response too large" }
                        out.write(buffer, 0, n)
                    }
                    out.toString("UTF-8")
                }
                JSONObject(result)
            } finally {
                connection.disconnect()
            }
        }
}
