package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginSessionBudgetTest {
    @Test fun singleAndBulkReadsShareOneLimitAcrossResponses() {
        val budget = PluginSessionBudget({ null }, 3)
        val first = budget.guard("ab".byteInputStream())
        assertEquals(2, first.read(ByteArray(8)))
        val second = budget.guard("cd".byteInputStream())
        assertEquals('c'.code, second.read())
        assertThrows(PluginResourceStop::class.java) { second.read() }
        assertThrows(PluginResourceStop::class.java) { budget.checkReady() }
    }

    @Test fun pressureStopsNextChunk() {
        var reason: String? = null
        val stream = PluginSessionBudget({ reason }).guard("abc".byteInputStream())
        assertEquals('a'.code, stream.read())
        reason = "critical heat"
        assertThrows(PluginResourceStop::class.java) { stream.read(ByteArray(2)) }
    }

    @Test fun activeSessionStopsBeforeAnotherNetworkRequest() {
        var calls = 0
        var pause: String? = null
        val client = McpDiscovery("https://example.invalid", testExchange = { request, _ ->
            calls++
            pause = "low memory"
            JSONObject().put("id", request.getInt("id")).put("jsonrpc", "2.0")
                .put("result", JSONObject().put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject())).toString()
        }).withResourceMonitor { pause }
        assertThrows(PluginResourceStop::class.java) { client.discover() }
        assertEquals(1, calls)
    }
}
