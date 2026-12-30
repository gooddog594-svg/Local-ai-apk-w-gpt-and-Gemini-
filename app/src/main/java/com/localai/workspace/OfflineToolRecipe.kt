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
        fun parse(raw: String): OfflineToolRecipe {
            require(raw.toByteArray(Charsets.UTF_8).size <= 4096)
            val json = JSONObject(raw)
            require(json.keys().asSequence().toSet() == setOf("schemaVersion", "name", "steps"))
            require(json.getInt("schemaVersion") == 1)
            val name = json.getString("name")
            require(name.length in 1..80 && name.none { it.isISOControl() })
            val steps = json.getJSONArray("steps")
            require(steps.length() in 1..5)
            return OfflineToolRecipe(name, (0 until steps.length()).map { OfflineTool.valueOf(steps.getString(it)) })
        }
    }
}
