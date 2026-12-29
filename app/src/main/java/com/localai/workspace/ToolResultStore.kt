package com.localai.workspace

import android.util.AtomicFile
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class SavedToolResult(val id: String, val kind: String, val text: String) {
    init {
        require(id.matches(Regex("[a-f0-9-]{36}")))
        require(kind in setOf("Offline tool", "MCP tool", "MCP context"))
        require(text.isNotBlank() && text.length <= 4000)
    }
}

/** Explicitly saved text results only. No server credentials, arguments or endpoint fields. */
internal class ToolResultStore(directory: File) {
    private val file = AtomicFile(File(directory, "tool-results-v1.json"))

    @Synchronized fun load(): List<SavedToolResult> {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return emptyList()
        val bytes = file.openRead().use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(out.size() + n <= 524288)
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
        val root = JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
        require(root.getInt("version") == 1)
        val array = root.getJSONArray("results")
        require(array.length() <= 20)
        return (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            SavedToolResult(item.getString("id"), item.getString("kind"), item.getString("text"))
        }.also { require(it.map { item -> item.id }.distinct().size == it.size) }
    }

    @Synchronized fun add(kind: String, text: String): List<SavedToolResult> {
        val old = load()
        require(old.size < 20) { "Saved result limit reached; remove one first" }
        val entry = SavedToolResult(UUID.randomUUID().toString(), kind, text.take(4000))
        return (old + entry).also(::write)
    }

    @Synchronized fun remove(id: String): List<SavedToolResult> {
        val old = load()
        require(old.any { it.id == id })
        return old.filterNot { it.id == id }.also(::write)
    }

    private fun write(results: List<SavedToolResult>) {
        val array = JSONArray()
        results.forEach { array.put(JSONObject().put("id", it.id).put("kind", it.kind).put("text", it.text)) }
        val bytes = JSONObject().put("version", 1).put("results", array).toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= 524288)
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }
}
