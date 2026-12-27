package com.localai.workspace

object PromptBudget {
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
