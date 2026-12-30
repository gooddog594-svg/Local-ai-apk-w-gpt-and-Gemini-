package com.localai.workspace

/** A shorter retry changes only the native input. The saved conversation stays intact. */
internal fun localChatWindow(messages: List<Pair<String, String>>, retry: Boolean, singleTurn: Boolean): List<Pair<String, String>> {
    if (!singleTurn) return messages.takeLast(256)
    require(retry && lastUnansweredMessage(messages) != null) { "No unanswered message to retry" }
    return messages.takeLast(1)
}
