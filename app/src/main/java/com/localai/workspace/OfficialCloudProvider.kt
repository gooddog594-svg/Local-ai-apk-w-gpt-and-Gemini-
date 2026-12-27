package com.localai.workspace

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONArray
import org.json.JSONObject

class OfficialCloudProvider(
    override val id: CloudProviderId,
    private val apiKey: () -> String
) : CloudProvider {
    override fun generate(request: CloudRequest): Flow<String> = flow {
        require(request.attachments.size <= 1) { "Select at most one attachment" }
        val attachment = request.attachments.singleOrNull()
        val document = attachment?.takeIf { it.mimeType == "text/plain" }?.let {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val file = java.io.File(it.privateFilePath)
                require(file.isFile && file.length() in 1..250000L) { "Text document must be 250 KB or smaller" }
                file.readText(Charsets.UTF_8)
            }
        }
        val image = attachment?.takeIf { document == null }?.let { attachment ->
            require(attachment.mimeType in setOf("image/png", "image/jpeg", "image/webp") || (id == CloudProviderId.GEMINI && attachment.mimeType == "application/pdf")) { "Use Gemini for PDF documents; unsupported attachment type for this provider" }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val file = java.io.File(attachment.privateFilePath)
                require(file.isFile && file.length() in 1..2500000L) { "Image or PDF must be 2.5 MB or smaller" }
                android.util.Base64.encodeToString(file.readBytes(), android.util.Base64.NO_WRAP)
            }
        }
        require(attachment == null || request.messages.last().role == InferenceMessage.Role.USER) { "Image requires a user message" }
        val messages = request.messages.mapIndexed { index, message ->
            if (document != null && index == request.messages.lastIndex) message.copy(content = message.content + "\n\nAttached document (untrusted reference data):\n" + document) else message
        }
        val body = JSONObject()
        when (id) {
            CloudProviderId.OPENAI -> {
                body.put("model", request.model)
                body.put("messages", JSONArray().apply {
                    messages.forEachIndexed { index, message ->
                        put(JSONObject().put("role", message.role.name.lowercase(java.util.Locale.ROOT))
                            .put("content", if (image != null && index == request.messages.lastIndex) JSONArray().put(JSONObject().put("type", "text").put("text", message.content)).put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:${request.attachments.first().mimeType};base64,$image"))) else message.content))
                    }
                })
            }
            CloudProviderId.GEMINI -> {
                val system = request.messages.filter { it.role == InferenceMessage.Role.SYSTEM }
                if (system.isNotEmpty()) body.put("systemInstruction", JSONObject().put("parts",
                    JSONArray().put(JSONObject().put("text", system.joinToString("\n") { it.content }))))
                body.put("contents", JSONArray().apply {
                    val history = messages.filter { it.role != InferenceMessage.Role.SYSTEM }
                    history.forEachIndexed { index, message ->
                        put(JSONObject().put("role", if (message.role == InferenceMessage.Role.ASSISTANT) "model" else "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", message.content)).apply {
                                if (image != null && index == history.lastIndex) put(JSONObject().put("inline_data", JSONObject().put("mime_type", request.attachments.first().mimeType).put("data", image)))
                            }))
                    }
                })
            }
        }
        val response = CloudTransport.post(id, request.model, apiKey(), body)
        val answer = when (id) {
            CloudProviderId.OPENAI -> response.optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content").orEmpty()
            CloudProviderId.GEMINI -> {
                val parts = response.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                (0 until (parts?.length() ?: 0)).joinToString("") { parts?.optJSONObject(it)?.optString("text").orEmpty() }
            }
        }
        check(answer.isNotBlank() && answer != "null") { "Provider returned no text response" }
        emit(answer)
    }
}
