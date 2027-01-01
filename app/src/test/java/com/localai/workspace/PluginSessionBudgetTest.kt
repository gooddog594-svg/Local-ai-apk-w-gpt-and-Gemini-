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
    @Test fun rejectsOverBudgetPostsBeforeTransportAndReportsUsage() {
        val budget = PluginSessionBudget({ null }, limit = 10, outboundLimit = 5, postLimit = 2)
        budget.beginPost(3)
        budget.account(4)
        budget.beginPost(2)
        assertEquals(PluginSessionUsage(2, 5, 4), budget.usage())
        assertThrows(PluginResourceStop::class.java) { budget.beginPost(0) }
        assertThrows(PluginResourceStop::class.java) { budget.account(1) }
        assertEquals(PluginSessionUsage(2, 5, 4), budget.usage())
        val other = PluginSessionBudget({ null }, outboundLimit = 4)
        assertThrows(PluginResourceStop::class.java) { other.beginPost(5) }
        assertEquals(PluginSessionUsage(0, 0, 0), other.usage())
    }

    @Test fun skipCannotBypassResponseBudget() {
        val budget = PluginSessionBudget({ null }, 3)
        val stream = budget.guard("abcdef".byteInputStream())
        assertEquals(2L, stream.skip(2))
        assertEquals(2, budget.usage().acceptedResponseBytes)
        assertThrows(PluginResourceStop::class.java) { stream.skip(2) }
        assertFalse(stream.markSupported())
    }

    @Test fun conservativeProfileHasFreshQuotaPerDiscoveryAndStopsBeforeThirteenthPost() {
        var calls = 0
        val client = McpDiscovery("https://example.invalid", testExchange = { request, notification ->
            calls++
            if (notification) "" else {
                val id = request.getInt("id")
                val result = when (request.getString("method")) {
                    "initialize" -> JSONObject().put("protocolVersion", "2025-03-26")
                        .put("capabilities", JSONObject().put("tools", JSONObject()).put("resources", JSONObject()))
                    "tools/list" -> JSONObject().put("tools", org.json.JSONArray()).put("nextCursor", "page$id")
                    "resources/list" -> JSONObject().put("resources", org.json.JSONArray()).put("nextCursor", "page$id")
                    else -> error("Unexpected request")
                }
                JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString()
            }
        }).withResourceProfile(McpResourceProfile.CONSERVATIVE)
        repeat(2) { round ->
            assertThrows(PluginResourceStop::class.java) { client.discover() }
            assertEquals((round + 1) * 12, calls)
            assertEquals(12, client.lastUsage!!.attemptedPosts)
            assertTrue(client.lastUsage!!.preparedBodyBytes > 0)
            assertTrue(client.lastUsage!!.acceptedResponseBytes > 0)
        }
        assertEquals(McpResourceProfile.STANDARD, McpResourceProfile.fromSaved("unknown"))
    }
}
