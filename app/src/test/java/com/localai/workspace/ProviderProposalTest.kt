package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class ProviderProposalTest {
    private fun read(raw: String) = McpAiProposal.fromReply(raw, setOf("lookup"))

    @Test fun bothConnectorsYieldSameReviewArguments() {
        val open = """{"type":"function","id":"abc","function":{"name":"lookup","arguments":"{\"q\":\"abc\"}"}}"""
        val gemini = """{"functionCall":{"name":"lookup","args":{"q":"abc"}}}"""
        val neutral = """{"name":"lookup","arguments":{"q":"abc"}}"""
        assertNotNull(read(neutral))
        assertEquals(read(neutral), read(open))
        assertEquals(read(neutral), read(gemini))
    }

    @Test fun rejectsUnselectedOrAmbiguousCalls() {
        listOf(
            """{"functionCall":{"name":"unknown","args":{}}}""",
            """{"functionCall":{"name":"lookup","args":{}},"approved":true}""",
            """{"type":"function","function":{"name":"lookup","arguments":"{} {}"}}""",
            """{"functionCall":{"name":"lookup","args":[]}}""",
            """{"name":"lookup","arguments":{}} trailing""",
            """{"name":"lookup","arguments":{"nested":""" + "[".repeat(9000) + "]".repeat(9000) + "}}"
        ).forEach { assertNull(read(it)) }
    }
}
