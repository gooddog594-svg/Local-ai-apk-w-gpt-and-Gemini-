package com.localai.workspace

import org.json.JSONArray

internal object OfflineDocuments {
    private fun parseCsv(input: String): JSONArray {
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
        return rows
    }

    fun csvRows(input: String): String =
        parseCsv(input).toString().also { require(it.length <= 8192) { "Result exceeds limit" } }

    /** Counts cells without echoing header names or values; no formulas or file access. */
    fun csvProfile(input: String): String {
        val rows = parseCsv(input)
        require(rows.length() > 0) { "Enter CSV rows" }
        val widths = (0 until rows.length()).map { rows.getJSONArray(it).length() }
        val columns = widths.maxOrNull() ?: 0
        val decimal = Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")
        return buildString {
            appendLine("Rows (including any header): ${rows.length()}")
            appendLine("Columns: $columns")
            appendLine("Rows with fewer than $columns columns: ${widths.count { it < columns }}")
            appendLine("Column profile (no header inferred):")
            for (col in 0 until columns) {
                var missing = 0
                var blank = 0
                var numeric = 0
                var other = 0
                for (row in 0 until rows.length()) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException("CSV profile cancelled")
                    val cells = rows.getJSONArray(row)
                    if (col >= cells.length()) { missing++; continue }
                    val value = cells.getString(col).trim()
                    when {
                        value.isEmpty() -> blank++
                        value.length <= 128 && decimal.matches(value) && value.toDoubleOrNull()?.isFinite() == true -> numeric++
                        else -> other++
                    }
                }
                appendLine("Column ${col + 1}: numeric=$numeric, other=$other, blank=$blank, missing=$missing")
            }
        }.trimEnd().also { require(it.length <= 8192) }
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
