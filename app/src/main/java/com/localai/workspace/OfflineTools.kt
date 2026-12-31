package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal enum class OfflineToolCategory(val label: String) {
    TEXT("Text and documents"), DATA("Data and calculation"), DEVELOPMENT("Development"),
    INTEGRITY("Integrity"), NETWORK("Network and URLs")
}

internal enum class OfflineTool(val label: String, val category: OfflineToolCategory) {
    TEXT_STATS("Text statistics", OfflineToolCategory.TEXT), JSON_FORMAT("JSON format", OfflineToolCategory.DATA), CALCULATOR("Calculator", OfflineToolCategory.DATA),
    SHA256("SHA-256 text digest", OfflineToolCategory.INTEGRITY), UNIQUE_LINES("Unique sorted lines", OfflineToolCategory.TEXT), URI_INSPECT("URI inspection (no request)", OfflineToolCategory.NETWORK),
    JSON_KEYS("JSON top-level keys", OfflineToolCategory.DATA),
    ACTIONS_LOG("GitHub Actions annotation counts", OfflineToolCategory.DEVELOPMENT), PATCH_STATS("Unified diff line counts", OfflineToolCategory.DEVELOPMENT),
    CSV_PROFILE("CSV column profile", OfflineToolCategory.DATA), CSV_ROWS("CSV to JSON rows", OfflineToolCategory.DATA), MARKDOWN_OUTLINE("Markdown heading outline", OfflineToolCategory.TEXT),
    ANDROID_CRASH("Android crash summary", OfflineToolCategory.DEVELOPMENT),
    JSON_STRUCTURE("JSON structure summary", OfflineToolCategory.DATA),
    PATH_INVENTORY("Pasted project path inventory", OfflineToolCategory.DEVELOPMENT)
}

/** Built-in deterministic tools only: no network, shell, filesystem or model access. */
internal object OfflineTools {
    const val INPUT_LIMIT = 16384
    fun run(tool: OfflineTool, input: String): String {
        require(input.length <= INPUT_LIMIT && '\u0000' !in input) { "Input exceeds limit or contains unsupported characters" }
        return when (tool) {
            OfflineTool.JSON_STRUCTURE -> OfflineStructure.jsonSummary(formatJson(input))
            OfflineTool.PATH_INVENTORY -> OfflineStructure.pathSummary(input)
            OfflineTool.ANDROID_CRASH -> AndroidCrashSummary.fromLog(input)
            OfflineTool.CSV_PROFILE -> OfflineDocuments.csvProfile(input)
            OfflineTool.CSV_ROWS -> OfflineDocuments.csvRows(input)
            OfflineTool.MARKDOWN_OUTLINE -> OfflineDocuments.outline(input)
            OfflineTool.ACTIONS_LOG -> actionsCounts(input)
            OfflineTool.PATCH_STATS -> patchCounts(input)
            OfflineTool.TEXT_STATS -> {
                val words = Regex("\\S+").findAll(input).count()
                val lines = if (input.isEmpty()) 0 else input.count { it == '\n' } + 1
                "Characters (UTF-16): ${input.length}\nUTF-8 bytes: ${input.toByteArray(Charsets.UTF_8).size}\nWords: $words\nLines: $lines"
            }
            OfflineTool.JSON_FORMAT -> formatJson(input)
            OfflineTool.SHA256 -> java.security.MessageDigest.getInstance("SHA-256")
                .digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
            OfflineTool.UNIQUE_LINES -> input.lineSequence().toSet().sorted().joinToString("\n")
                .also { require(it.length <= 8192) { "Result exceeds limit" } }
            OfflineTool.URI_INSPECT -> {
                val uri = java.net.URI(input.trim())
                require(uri.isAbsolute && uri.rawUserInfo == null && uri.rawFragment == null) { "Use an absolute URI without credentials or fragment" }
                "Scheme: ${uri.scheme}\nHost: ${uri.host.orEmpty()}\nPort: ${uri.port}\nPath: ${uri.rawPath.orEmpty()}\nQuery present: ${uri.rawQuery != null}"
                    .also { require(it.length <= 8192) }
            }
            OfflineTool.JSON_KEYS -> {
                val formatted = formatJson(input)
                val obj = JSONObject(formatted)
                obj.keys().asSequence().sorted().joinToString("\n").also { require(it.length <= 8192) }
            }
            OfflineTool.CALCULATOR -> {
                require(input.length <= 160) { "Expression too long" }
                Arithmetic(input).evaluate().toString()
            }
        }
    }

    private fun actionsCounts(input: String): String {
        val marker = Regex("""^(?:\d{4}-\d\d-\d\dT\S+ +)?(?:##\[(error|warning|notice)]|::(error|warning|notice)(?: |::))""")
        val counts = input.lineSequence().mapNotNull { line ->
            val match = marker.find(line.trimStart()) ?: return@mapNotNull null
            match.groups[1]?.value ?: match.groups[2]?.value
        }.groupingBy { it }.eachCount()
        return "Annotation lines in excerpt\nErrors: ${counts["error"] ?: 0}\nWarnings: ${counts["warning"] ?: 0}\nNotices: ${counts["notice"] ?: 0}"
    }

    private fun patchCounts(input: String): String {
        val header = Regex("""^@@ -\d+(?:,(\d+))? \+\d+(?:,(\d+))? @@""")
        var oldLeft = 0
        var newLeft = 0
        var hunks = 0
        var added = 0
        var removed = 0
        for (line in input.lineSequence()) {
            val match = header.find(line)
            when {
                match != null -> {
                    hunks++
                    oldLeft = match.groups[1]?.value?.toInt() ?: 1
                    newLeft = match.groups[2]?.value?.toInt() ?: 1
                }
                line.startsWith("diff --git ") -> { oldLeft = 0; newLeft = 0 }
                line.startsWith("+") && newLeft > 0 -> { added++; newLeft-- }
                line.startsWith("-") && oldLeft > 0 -> { removed++; oldLeft-- }
                line.startsWith(" ") && oldLeft > 0 && newLeft > 0 -> { oldLeft--; newLeft-- }
            }
        }
        require(hunks > 0) { "Paste a Git patch including @@ hunk headers" }
        return "Git patch excerpt\nHunks: $hunks\nAdded lines: $added\nRemoved lines: $removed"
    }

    private fun formatJson(input: String): String {
        var quoted = false
        var escaped = false
        var depth = 0
        input.forEach { c ->
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{', '[' -> { require(++depth <= 32) { "JSON nesting limit exceeded" } }
                '}', ']' -> { require(--depth >= 0) }
                '\'', '/', '#' -> error("Use standard JSON strings without comments")
            }
        }
        require(!quoted && depth == 0)
        val tokener = JSONTokener(input)
        val value = tokener.nextValue()
        require(tokener.nextClean() == '\u0000') { "Unexpected trailing JSON content" }
        val formatted = when (value) {
            is JSONObject -> value.toString(2)
            is JSONArray -> value.toString(2)
            else -> error("Enter a JSON object or array")
        }
        require(formatted.length <= 8192) { "Formatted result exceeds 8,192 characters" }
        return formatted
    }

    private class Arithmetic(private val source: String) {
        private var pos = 0
        fun evaluate(): Double {
            val value = expression(0)
            space()
            require(pos == source.length) { "Unexpected characters" }
            return finite(value)
        }
        private fun finite(value: Double): Double {
            require(value.isFinite()) { "Result is not finite" }
            return value
        }
        private fun space() { while (pos < source.length && source[pos].isWhitespace()) pos++ }
        private fun take(c: Char): Boolean {
            space()
            return if (pos < source.length && source[pos] == c) { pos++; true } else false
        }
        private fun expression(depth: Int): Double {
            var result = term(depth)
            while (true) result = when {
                take('+') -> finite(result + term(depth))
                take('-') -> finite(result - term(depth))
                else -> return result
            }
        }
        private fun term(depth: Int): Double {
            var result = factor(depth)
            while (true) result = when {
                take('*') -> finite(result * factor(depth))
                take('/') -> {
                    val divisor = factor(depth)
                    require(divisor != 0.0) { "Division by zero" }
                    finite(result / divisor)
                }
                else -> return result
            }
        }
        private fun factor(depth: Int): Double {
            require(depth <= 20) { "Expression nesting limit exceeded" }
            if (take('+')) return factor(depth + 1)
            if (take('-')) return -factor(depth + 1)
            if (take('(')) {
                val result = expression(depth + 1)
                require(take(')')) { "Missing closing parenthesis" }
                return result
            }
            space()
            val start = pos
            while (pos < source.length && (source[pos] in '0'..'9' || source[pos] == '.')) pos++
            require(pos > start) { "Expected a number" }
            return finite(requireNotNull(source.substring(start, pos).toDoubleOrNull()) { "Invalid number" })
        }
    }
}
