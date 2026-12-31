package com.localai.workspace

/** Limits only the outbound conversation. The local message store is not changed. */
internal fun cloudChatWindow(messages: List<Pair<String, String>>, latestOnly: Boolean): List<Pair<String, String>> {
    require(lastUnansweredMessage(messages) != null) { "No unanswered user message" }
    return messages.takeLast(if (latestOnly) 1 else 256)
}
