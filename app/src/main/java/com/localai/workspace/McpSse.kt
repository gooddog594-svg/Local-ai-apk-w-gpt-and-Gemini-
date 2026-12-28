package com.localai.workspace

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import org.json.JSONObject

/** Streamable HTTP SSE response decoder. No partial or unrelated event is returned as a result. */
internal object McpSse {
    fun readResponse(input: InputStream, id: Int, deadlineNanos: Long): String {
        val stream = input.buffered()
        val line = ByteArrayOutputStream()
        val data = StringBuilder()
        var wireBytes = 0
        var skipLf = false
        var firstLine = true
        fun finishLine(): String? {
            var text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(line.toByteArray())).toString()
            line.reset()
            if (firstLine) {
                text = text.removePrefix("\uFEFF")
                firstLine = false
            }
            if (text.isEmpty()) {
                if (data.isNotEmpty()) {
                    val raw = data.toString().dropLast(1)
                    data.setLength(0)
                    if (raw.isBlank()) return null
                    val message = JSONObject(raw)
                    if (message.opt("id") == id && !message.has("method")) return raw
                }
            } else if (text == "data" || text.startsWith("data:")) {
                val value = if (text == "data") "" else text.substring(5).removePrefix(" ")
                data.append(value).append('\n')
            }
            return null
        }
        while (wireBytes < 1024 * 1024) {
            require(System.nanoTime() < deadlineNanos) { "MCP stream deadline exceeded" }
            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("MCP stream interrupted")
            val byte = stream.read()
            if (byte < 0) break
            wireBytes++
            if (skipLf) {
                skipLf = false
                if (byte == 10) continue
            }
            if (byte == 10 || byte == 13) {
                skipLf = byte == 13
                finishLine()?.let { return it }
            } else line.write(byte)
        }
        throw IllegalStateException("MCP stream ended without a matching response")
    }
}
