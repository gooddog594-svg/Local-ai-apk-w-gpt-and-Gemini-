package com.localai.workspace

import org.json.JSONArray

internal object OfflineDocuments {
    fun csvRows(input: String): String {
        require(input.length <= OfflineTools.INPUT_LIMIT)
        val rows = JSONArray()
        var row = JSONArray()
        var i = 0
        while (i < input.length) {
            val field = StringBuilder()
            if (input[i] == '"') {
                i++
                while (true) {
                    require(i < input.length) { "Unclosed quoted CSV field" }
                    val ch = input[i++]
                    if (ch != '"') field.append(ch)
                    else if (input.getOrNull(i) == '"') { field.append('"'); i++ }
                    else break
                }
            } else {
                while (i < input.length && input[i] !in ",\r\n") {
                    require(input[i] != '"') { "Unexpected quote in CSV field" }
                    field.append(input[i++])
                }
            }
            require(row.length() < 64) { "Maximum 64 columns per row" }
            row.put(field.toString())
            when (input.getOrNull(i)) {
                ',' -> {
                    i++
                    if (i < input.length) continue
                    require(row.length() < 64) { "Maximum 64 columns per row" }
                    row.put("")
                }
                '\r' -> { i++; if (input.getOrNull(i) == '\n') i++ }
                '\n' -> i++
                null -> Unit
                else -> error("Expected comma or newline after closing quote")
            }
            require(rows.length() < 256) { "Maximum 256 CSV rows" }
            rows.put(row)
            row = JSONArray()
        }
        return rows.toString().also { require(it.length <= 8192) { "Result exceeds limit" } }
    }

    fun outline(input: String): String {
        require(input.length <= OfflineTools.INPUT_LIMIT)
        var fence: String? = null
        val heading = Regex("^ {0,3}(#{1,6})[ \\t]+(.+)$")
        val output = mutableListOf<String>()
        for (line in input.lineSequence()) {
            val trimmed = line.trimStart(' ')
            if (line.length - trimmed.length > 3) continue
            val marker = trimmed.firstOrNull()
            if (marker == '`' || marker == '~') {
                val run = trimmed.takeWhile { it == marker }
                val open = fence
                if (open == null && run.length >= 3) fence = run
                else if (open != null && run.startsWith(open) && trimmed.drop(run.length).isBlank()) fence = null
                continue
            }
            if (fence != null) continue
            val match = heading.matchEntire(line) ?: continue
            output.add(match.groupValues[1] + " " + match.groupValues[2].trim())
        }
        require(output.isNotEmpty()) { "No # headings found outside fenced code" }
        return output.joinToString("\n").also { require(it.length <= 8192) { "Result exceeds limit" } }
    }
}
