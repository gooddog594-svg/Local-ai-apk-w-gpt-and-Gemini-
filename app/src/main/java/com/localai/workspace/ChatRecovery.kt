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
