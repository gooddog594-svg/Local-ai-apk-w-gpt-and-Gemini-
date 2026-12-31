package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal object OfflineStructure {
    /** Called after the existing bounded JSON parser. Count types without echoing values. */
    fun jsonSummary(formatted: String): String {
        val root = JSONTokener(formatted).nextValue()
        val counts = linkedMapOf("Objects" to 0, "Arrays" to 0, "Strings" to 0,
            "Numbers" to 0, "Booleans" to 0, "Nulls" to 0)
        val nodes = ArrayDeque<Pair<Any?, Int>>()
        nodes.add(root to 0)
        var deepest = 0
        var visited = 0
        while (nodes.isNotEmpty()) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Summary cancelled")
            val (value, depth) = nodes.removeLast()
            require(++visited <= 16384)
            deepest = maxOf(depth, deepest)
            val label = when (value) {
                is JSONObject -> {
                    value.keys().forEach { nodes.add(value.get(it) to depth + 1) }
                    "Objects"
                }
                is JSONArray -> {
                    repeat(value.length()) { nodes.add(value.get(it) to depth + 1) }
                    "Arrays"
                }
                null, JSONObject.NULL -> "Nulls"
                is String -> "Strings"
                is Boolean -> "Booleans"
                is Number -> "Numbers"
                else -> error("Unexpected JSON value")
            }
            counts[label] = counts.getValue(label) + 1
        }
        return "Maximum depth from root: $deepest\n" + counts.entries.joinToString("\n") { "${it.key}: ${it.value}" }
    }

    /** Counts supplied relative paths; never opens or probes a directory. */
    fun pathSummary(input: String): String {
        val paths = input.lineSequence().filter { it.isNotBlank() }.map { it.trim() }.toList()
        require(paths.isNotEmpty() && paths.size <= 2048)
        paths.forEach { path ->
            require(path.length <= 512 && path.split('/').all {
                it.isNotEmpty() && it != "." && it != ".."
            } && path.none { it.isISOControl() || it == '\\' || it == ':' }) { "Use relative paths, one per line" }
        }
        val distinct = paths.toSet()
        val extensions = distinct.groupingBy {
            val name = it.substringAfterLast('/')
            if (!name.contains('.') || name.startsWith('.') && name.count { ch -> ch == '.' } == 1)
                "(no extension)"
            else name.substringAfterLast('.').lowercase(java.util.Locale.ROOT).take(30).ifEmpty { "(no extension)" }
        }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        return buildString {
            appendLine("Unique paths: ${distinct.size}")
            appendLine("Duplicate lines: ${paths.size - distinct.size}")
            appendLine("Maximum directory depth: ${distinct.maxOf { path -> path.count { it == '/' } }}")
            extensions.take(20).forEach { appendLine("${it.key}: ${it.value}") }
            if (extensions.size > 20) appendLine("Additional extension categories omitted.")
        }.trimEnd()
    }
}
