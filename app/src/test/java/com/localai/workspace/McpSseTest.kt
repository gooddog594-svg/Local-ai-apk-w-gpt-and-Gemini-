package com.localai.workspace

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class McpSseTest {
    private fun parse(input: String, id: Int = 7): String =
        McpSse.readResponse(ByteArrayInputStream(input.toByteArray(Charsets.UTF_8)), id,
            System.nanoTime() + 5_000_000_000L)

    @Test fun ignoresNotificationsAndOtherResponses() {
        val source = ": keepalive\r\n\r\n" +
            "data: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\"}\r\n\r\n" +
            "data: {\"jsonrpc\":\"2.0\",\"id\":6,\"result\":{}}\r\n\r\n" +
            "data: {\"jsonrpc\":\"2.0\",\"id\":7,\r\n" +
            "data: \"result\":{\"ok\":true}}\r\n\r\n"
        assertTrue(McpProtocol.result(parse(source), 7).getBoolean("ok"))
    }

    @Test fun acceptsCrOnlyAndUtf8Bom() {
        val source = "\uFEFFdata: {\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{\"name\":\"café\"}}\r\r"
        assertEquals("café", McpProtocol.result(parse(source), 7).getString("name"))
    }

    @Test fun rejectsIncompleteWrongIdAndOversizedStream() {
        assertTrue(runCatching { parse("data: {\"id\":7,\"result\":{}}\n") }.isFailure)
        assertTrue(runCatching { parse("data: {\"id\":8,\"result\":{}}\n\n") }.isFailure)
        assertTrue(runCatching { parse("x".repeat(1024 * 1024 + 1)) }.isFailure)
    }

    @Test fun interruptedStreamStopsBeforeReading() {
        val input = ByteArrayInputStream("data: {}\n\n".toByteArray())
        val available = input.available()
        try {
            Thread.currentThread().interrupt()
            val failure = runCatching {
                McpSse.readResponse(input, 7, System.nanoTime() + 5_000_000_000L)
            }.exceptionOrNull()
            assertTrue(failure is java.io.InterruptedIOException)
            assertEquals(available, input.available())
        } finally {
            Thread.interrupted()
        }
    }

    @Test fun rejectsExpiredDeadline() {
        assertTrue(runCatching {
            McpSse.readResponse(ByteArrayInputStream("data: {}\n\n".toByteArray()), 7, System.nanoTime() - 1)
        }.isFailure)
    }
}
