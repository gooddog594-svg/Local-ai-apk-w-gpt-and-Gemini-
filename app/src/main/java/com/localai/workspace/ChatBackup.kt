package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer

/** Portable text-only chat snapshot. No tokens, settings, or attachments. */
internal object ChatBackup {
    const val MAX_BYTES = 4 * 1024 * 1024
    private const val MAX_MESSAGES = 4096
    private val providers = setOf("Local", "Gemini", "OpenAI", "AI:Local", "AI:Gemini", "AI:OpenAI", "Compatible", "AI:Compatible")

    private fun validate(messages: List<Pair<String, String>>) {
        require(messages.size <= MAX_MESSAGES)
        var bytes = 0L
        messages.forEach { (body, source) ->
            bytes += body.toByteArray(Charsets.UTF_8).size
            require(bytes <= MAX_BYTES)
            require(source in providers && body.length <= 262144 && '\u0000' !in body)
        }
    }

    fun encode(messages: List<Pair<String, String>>): ByteArray {
        validate(messages)
        val array = JSONArray()
        messages.forEach { (body, source) -> array.put(JSONObject().put("body", body).put("source", source)) }
        return JSONObject().put("version", 1).put("messages", array).toString().toByteArray(Charsets.UTF_8)
            .also { require(it.size <= MAX_BYTES) { "Backup exceeds 4 MiB" } }
    }

    fun decode(input: InputStream): List<Pair<String, String>> {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(out.size() + n <= MAX_BYTES)
            out.write(buffer, 0, n)
        }
        val json = JSONObject(Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(out.toByteArray())).toString())
        require(json.get("version") == 1)
        val array = json.getJSONArray("messages")
        require(array.length() <= MAX_MESSAGES)
        return (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            val body = entry.get("body")
            val source = entry.get("source")
            require(body is String && source is String) { "Invalid message at position ${index + 1}" }
            body to source
        }.also(::validate)
    }

    /** Repeated imports are harmless; incompatible chat histories never get merged or replaced. */
    fun missingSuffix(current: List<Pair<String, String>>, backup: List<Pair<String, String>>): List<Pair<String, String>> {
        validate(backup)
        val common = minOf(current.size, backup.size)
        require(current.take(common) == backup.take(common)) { "Backup is not a prefix or extension of the current chat" }
        return backup.drop(current.size)
    }
}
