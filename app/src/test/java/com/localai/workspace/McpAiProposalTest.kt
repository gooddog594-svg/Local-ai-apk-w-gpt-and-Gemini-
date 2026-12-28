package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class McpAiProposalTest {
    @Test fun selectedToolProducesPreview() {
        val proposal = McpAiProposal.parse("""{"name":"lookup","arguments":{"query":"hello"}}""", setOf("lookup"))
        val request = proposal.requestPreview(7)
        assertEquals("tools/call", request.getString("method"))
        assertEquals(7, request.getInt("id"))
        assertEquals("hello", request.getJSONObject("params").getJSONObject("arguments").getString("query"))
    }

    @Test fun unselectedToolRejected() {
        assertTrue(runCatching {
            McpAiProposal.parse("""{"name":"other","arguments":{}}""", setOf("lookup"))
        }.isFailure)
    }

    @Test fun extraFieldsRejected() {
        assertTrue(runCatching {
            McpAiProposal.parse("""{"name":"lookup","arguments":{},"approved":true}""", setOf("lookup"))
        }.isFailure)
    }

    @Test fun oversizedProposalRejected() {
        val raw = """{"name":"lookup","arguments":{"query":"${"x".repeat(65536)}"}}"""
        assertTrue(runCatching { McpAiProposal.parse(raw, setOf("lookup")) }.isFailure)
    }
}
