package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class McpProtocolTest {
    @Test fun discoveryRequests() {
        assertEquals("initialize", McpProtocol.initialize(1).getString("method"))
        assertFalse(McpProtocol.initialized().has("id"))
        val request = McpProtocol.listTools(2, "next")
        assertEquals("tools/list", request.getString("method"))
        assertEquals("next", request.getJSONObject("params").getString("cursor"))
    }

    @Test fun validatesResponses() {
        val valid = """{"jsonrpc":"2.0","id":2,"result":{"tools":[]}}"""
        assertEquals(0, McpProtocol.result(valid, 2).getJSONArray("tools").length())
        assertTrue(runCatching { McpProtocol.result(valid, 3) }.isFailure)
        assertTrue(runCatching { McpProtocol.result("""{"jsonrpc":"2.0","id":2,"error":{"code":-32601}}""", 2) }.isFailure)
        assertTrue(runCatching { McpProtocol.result(valid + " ".repeat(1048576), 2) }.isFailure)
    }
}
