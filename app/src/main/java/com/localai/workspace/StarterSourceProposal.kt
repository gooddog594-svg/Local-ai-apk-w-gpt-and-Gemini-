package com.localai.workspace

import org.json.JSONObject
import org.json.JSONTokener

/** Provider-neutral source proposal: no automatic execution, installation or publication. */
internal object StarterSourceProposal {
    private val paths = listOf("index.html", "styles.css", "app.js", "README.md")
    fun prompt(title: String, goal: String): String {
        require(title.isNotBlank() && title.length <= 80 && goal.isNotBlank() && goal.length <= 2000)
        return "Create an original small offline-first web app. Project name: $title. Requirements: $goal. " +
            "Return one JSON object only, with exactly the key files, containing four objects with exactly path and content string keys. " +
            "Use exactly these relative filenames: index.html, styles.css, app.js, README.md. " +
            "Provide complete UTF-8 source, at most 32768 bytes per file. No external dependencies, network access, credentials, " +
            "or installation scripts. Never claim a test was executed. Include manual test steps in README.md."
    }

    fun parse(reply: String): List<StarterFile> {
        require(reply.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { "Proposal exceeds size limit" }
        val trimmed = reply.trim()
        val raw = if (trimmed.startsWith("```json\n") && trimmed.endsWith("\n```"))
            trimmed.removePrefix("```json\n").removeSuffix("\n```") else trimmed
        // Keep the platform JSON parser away from deeply nested untrusted proposals.
        var depth = 0
        var quoted = false
        var escaped = false
        for (char in raw) {
            if (quoted) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') quoted = false
            } else when (char) {
                '"' -> quoted = true
                '{', '[' -> { depth++; require(depth <= 8) }
                '}', ']' -> { depth--; require(depth >= 0) }
                '\u0000' -> error("Invalid proposal")
            }
        }
        require(!quoted && depth == 0)
        val tokenizer = JSONTokener(raw)
        val root = tokenizer.nextValue() as? JSONObject ?: error("Expected a JSON object")
        require(tokenizer.nextClean() == '\u0000' && root.keys().asSequence().toSet() == setOf("files"))
        val array = root.getJSONArray("files")
        require(array.length() == paths.size)
        val source = mutableMapOf<String, String>()
        for (i in 0 until array.length()) {
            val file = array.getJSONObject(i)
            require(file.keys().asSequence().toSet() == setOf("path", "content"))
            val path = file.get("path") as? String ?: error("Invalid filename")
            val content = file.get("content") as? String ?: error("Invalid file content")
            require(path in paths && path !in source) { "Unexpected or duplicate source filename" }
            require(content.isNotBlank() && '\u0000' !in content && content.toByteArray(Charsets.UTF_8).size <= 32 * 1024)
            source[path] = content
        }
        return paths.map { StarterFile(it, source.getValue(it)) }
    }
}
