package com.localai.workspace

import org.json.JSONObject

/** A small declarative, non-executable SDK: only named app-owned deterministic operations. */
internal data class OfflineToolRecipe(val name: String, val steps: List<OfflineTool>) {
    fun toJson(): String {
        require(name.isNotBlank() && name.length <= 80 && name.none { it.isISOControl() })
        require(steps.size in 1..5)
        val values = org.json.JSONArray()
        steps.forEach { values.put(it.name) }
        return JSONObject().put("schemaVersion", 1).put("name", name).put("steps", values).toString()
    }

    fun run(input: String): String {
        require(steps.size in 1..5)
        var current = input
        steps.forEach { tool ->
            require(current.length <= OfflineTools.INPUT_LIMIT)
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Recipe cancelled")
            current = OfflineTools.run(tool, current)
        }
        require(current.length <= 8192)
        return current
    }

    companion object {
        fun read(input: java.io.InputStream): OfflineToolRecipe {
            val bytes = ByteArray(4097)
            var size = 0
            while (size < bytes.size) {
                val n = input.read(bytes, size, bytes.size - size)
                if (n < 0) break
                require(n > 0)
                size += n
            }
            require(size in 1..4096)
            val raw = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes, 0, size)).toString()
            return parse(raw.removePrefix("\uFEFF"))
        }

        fun parse(raw: String): OfflineToolRecipe {
            require(raw.toByteArray(Charsets.UTF_8).size <= 4096)
            // A recipe needs only the outer object and one steps array.
            var depth = 0
            var quoted = false
            var escaped = false
            for (ch in raw) {
                when {
                    escaped -> escaped = false
                    quoted && ch == '\\' -> escaped = true
                    ch == '"' -> quoted = !quoted
                    !quoted && (ch == '[' || ch == '{') -> require(++depth <= 2)
                    !quoted && (ch == ']' || ch == '}') -> require(--depth >= 0)
                    !quoted && (ch == '\'' || ch == '/' || ch == '#') -> throw IllegalArgumentException("Use JSON syntax")
                }
            }
            require(!quoted && depth == 0)
            val tokens = org.json.JSONTokener(raw)
            val json = tokens.nextValue() as? JSONObject ?: throw IllegalArgumentException("Expected recipe object")
            require(tokens.nextClean() == '\u0000' && '\u0000' !in raw)
            require(json.keys().asSequence().toSet() == setOf("schemaVersion", "name", "steps"))
            require(json.get("schemaVersion") == 1)
            val name = json.get("name") as? String ?: throw IllegalArgumentException("Invalid recipe name")
            require(name.isNotBlank() && name.length in 1..80 && name.none { it.isISOControl() })
            val steps = json.getJSONArray("steps")
            require(steps.length() in 1..5)
            return OfflineToolRecipe(name, (0 until steps.length()).map { OfflineTool.valueOf(steps.getString(it)) })
        }
    }
}
