package com.localai.workspace

import kotlinx.coroutines.flow.Flow

enum class CloudProviderId { OPENAI, GEMINI }

data class ChatAttachment(
    val displayName: String,
    val mimeType: String,
    val privateFilePath: String
)

data class CloudRequest(
    val model: String,
    val messages: List<InferenceMessage>,
    val attachments: List<ChatAttachment> = emptyList()
) {
    init {
        require(model.isNotBlank())
        require(messages.isNotEmpty())
    }
}

/** Providers must use official APIs, respect quotas and never log credentials.
 * Attachments may only be transmitted after explicit user consent.
 */
interface CloudProvider {
    val id: CloudProviderId
    fun generate(request: CloudRequest): Flow<String>
}
