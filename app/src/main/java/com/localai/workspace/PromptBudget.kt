package com.localai.workspace

object PromptBudget {
    // Transport guard only; native llama.cpp then checks actual token count.
    // Preserve the last user message without silently truncating it.
    fun forLocalChat(messages: List<InferenceMessage>, maxChars: Int = 65536): List<InferenceMessage> {
        require(messages.lastOrNull()?.role == InferenceMessage.Role.USER) { "A user message is required" }
        require(messages.last().content.isNotBlank()) { "Message is empty" }
        require(messages.last().content.length <= maxChars) { "Message is too long for local chat" }
        require(messages.last().content.none { it == '\u0000' }) { "Message contains an unsupported null character" }
        val bounded = recent(messages.takeLast(256), maxChars).filter { it.content.isNotBlank() && it.content.none { ch -> ch == '\u0000' } }
        val turns = mutableListOf<InferenceMessage>()
        for ((index, message) in bounded.withIndex()) {
            if (turns.isEmpty() && message.role == InferenceMessage.Role.ASSISTANT) continue
            // A cancelled/failed request can leave adjacent user messages.
            // Merge those rather than producing an invalid alternating-role template.
            val previous = turns.lastOrNull()
            if (previous?.role == message.role) {
                // Keep the newest request intact if merging would exceed the transport budget.
                val merged = previous.content + "\n\n" + message.content
                val otherChars = turns.dropLast(1).sumOf { it.content.length }
                val remainingChars = bounded.drop(index + 1).sumOf { it.content.length }
                turns[turns.lastIndex] = if (merged.length <= maxChars - otherChars - remainingChars) {
                    previous.copy(content = merged)
                } else {
                    message
                }
            } else {
                turns.add(message)
            }
        }
        return turns
    }

    // Character budget is a preliminary guard, not a tokenizer.
    fun recent(messages: List<InferenceMessage>, maxChars: Int): List<InferenceMessage> {
        require(maxChars > 0)
        var remaining = maxChars
        val selected = mutableListOf<InferenceMessage>()
        for (message in messages.asReversed()) {
            if (message.content.length > remaining) break
            selected.add(message)
            remaining -= message.content.length
        }
        return selected.asReversed()
    }
}
