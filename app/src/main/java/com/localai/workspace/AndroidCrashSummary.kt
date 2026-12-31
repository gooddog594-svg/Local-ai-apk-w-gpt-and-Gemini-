package com.localai.workspace

/** Extract exception types and JVM frames without copying exception messages or log payloads. */
internal object AndroidCrashSummary {
    private val exception = Regex("""^(?:Caused by:\s*)?([\w.$]+(?:Exception|Error|Throwable))(?::|$)""")
    private val frame = Regex("""^at\s+([\w.$<>]+)\(([\w.$-]+:\d+|Native Method|Unknown Source)\)""")

    fun fromLog(input: String): String {
        require(input.length <= OfflineTools.INPUT_LIMIT)
        val groups = mutableListOf<MutableList<String>>()
        for (raw in input.lineSequence()) {
            val line = raw.substringAfter("AndroidRuntime:").trim()
            val type = exception.find(line)?.groupValues?.get(1)
            if (type != null) {
                if (groups.size == 6) break
                groups.add(mutableListOf(type.take(180)))
                continue
            }
            val current = groups.lastOrNull() ?: continue
            if (current.size > 3) continue
            val match = frame.find(line) ?: continue
            current.add("  " + match.groupValues[1].take(160) + " (" + match.groupValues[2].take(100) + ")")
        }
        require(groups.isNotEmpty()) { "No JVM exception or error found" }
        return groups.joinToString("\n\n") { it.joinToString("\n") }
    }
}
