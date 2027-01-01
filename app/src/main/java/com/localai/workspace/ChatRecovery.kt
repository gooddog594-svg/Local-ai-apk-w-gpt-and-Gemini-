package com.localai.workspace

/** A saved user message without a following assistant response may be retried explicitly. */
internal fun lastUnansweredMessage(messages: List<Pair<String, String>>): String? =
    messages.lastOrNull()?.takeUnless { it.second.startsWith("AI:") }?.first

internal enum class RecoveryContext(val label: String) {
    RECENT("Recent conversation"), LATEST_ONLY("Latest user message only"), CPU_SINGLE("Latest user message, temporary CPU context")
}

/** Metadata only; saved message text stays in the conversation table. Never stores credentials or attachment data. */
internal data class RequestAttempt(val provider: String, val model: String, val context: RecoveryContext, val hadAttachment: Boolean) {
    init {
        require(provider in setOf("Local", "Gemini", "OpenAI", "Compatible"))
        require(model.length <= 256 && model.none { it.isISOControl() })
        require(context != RecoveryContext.CPU_SINGLE || provider == "Local")
        require(!hadAttachment || provider in setOf("Gemini", "OpenAI"))
    }
    val latestOnly: Boolean get() = context != RecoveryContext.RECENT
    fun summary(): String = "Previous unfinished attempt: $provider" +
        (if (model.isBlank()) "" else " · $model") + " · ${context.label}" +
        (if (hadAttachment) " · Attachment was selected; check or reattach it before retrying." else "")
}

/** A preview of an unfinished local reply, never part of authoritative conversation history. */
internal data class PartialReply(val body: String, val tokens: Int) {
    init {
        require(tokens in 1..2048 && body.isNotBlank() && '\u0000' !in body)
        require(body.toByteArray(Charsets.UTF_8).size <= 262144)
    }
    companion object {
        fun decode(bytes: ByteArray, tokens: Int): PartialReply? {
            require(bytes.size <= 262144 && tokens in 1..2048)
            // A token boundary can split a UTF-8 character. Ignore the incomplete trailing
            // sequence instead of saving a replacement character that is not in the reply.
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE)
            val output = java.nio.CharBuffer.allocate(bytes.size)
            decoder.decode(java.nio.ByteBuffer.wrap(bytes), output, false)
            output.flip()
            val body = output.toString().replace("\u0000", "")
            return if (body.isBlank()) null else PartialReply(body, tokens)
        }
    }
}

internal fun interface PartialGenerationObserver {
    fun onPartial(bytes: ByteArray, tokens: Int)
}
