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
        require(request.attachments.isEmpty()) { "Cloud attachment uploads are not supported yet" }
        val body = JSONObject()
        when (id) {
            CloudProviderId.OPENAI -> {
                body.put("model", request.model)
                body.put("messages", JSONArray().apply {
                    request.messages.forEach { message ->
                        put(JSONObject().put("role", message.role.name.lowercase(java.util.Locale.ROOT))
                            .put("content", message.content))
                    }
                })
            }
            CloudProviderId.GEMINI -> {
                val system = request.messages.filter { it.role == InferenceMessage.Role.SYSTEM }
                if (system.isNotEmpty()) body.put("systemInstruction", JSONObject().put("parts",
                    JSONArray().put(JSONObject().put("text", system.joinToString("\n") { it.content }))))
                body.put("contents", JSONArray().apply {
                    request.messages.filter { it.role != InferenceMessage.Role.SYSTEM }.forEach { message ->
                        put(JSONObject().put("role", if (message.role == InferenceMessage.Role.ASSISTANT) "model" else "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", message.content))))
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
