package com.localai.workspace

/** A saved user message without a following assistant response may be retried explicitly. */
internal fun lastUnansweredMessage(messages: List<Pair<String, String>>): String? =
    messages.lastOrNull()?.takeUnless { it.second.startsWith("AI:") }?.first
