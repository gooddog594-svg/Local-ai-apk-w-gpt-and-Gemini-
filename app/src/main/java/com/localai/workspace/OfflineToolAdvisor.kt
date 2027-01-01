package com.localai.workspace

internal data class OfflineToolSuggestion(val tool: OfflineTool, val reason: String)

/** Explicit task wording only. Does not inspect chat, execute tools, or infer permissions. */
internal object OfflineToolAdvisor {
    private val rules = linkedMapOf(
        OfflineTool.TEXT_STATS to listOf("word count", "count words", "character count", "count characters", "text statistics"),
        OfflineTool.JSON_FORMAT to listOf("format json", "pretty print json", "prettify json"),
        OfflineTool.JSON_KEYS to listOf("json keys", "list json keys"),
        OfflineTool.JSON_STRUCTURE to listOf("json structure", "summarize json"),
        OfflineTool.CALCULATOR to listOf("calculate", "arithmetic", "calculator"),
        OfflineTool.SHA256 to listOf("sha256", "sha 256", "text digest"),
        OfflineTool.UNIQUE_LINES to listOf("unique lines", "deduplicate lines", "remove duplicate lines"),
        OfflineTool.URI_INSPECT to listOf("inspect url", "inspect uri", "parse url"),
        OfflineTool.ACTIONS_LOG to listOf("actions log", "ci annotations", "github actions annotations"),
        OfflineTool.PATCH_STATS to listOf("diff statistics", "patch stats", "count diff lines"),
        OfflineTool.CSV_PROFILE to listOf("csv profile", "csv column", "csv statistics"),
        OfflineTool.CSV_ROWS to listOf("csv to json", "convert csv"),
        OfflineTool.MARKDOWN_OUTLINE to listOf("markdown outline", "markdown headings"),
        OfflineTool.ANDROID_CRASH to listOf("android crash", "stack trace"),
        OfflineTool.PATH_INVENTORY to listOf("path inventory", "project paths")
    )

    fun recommend(goal: String): List<OfflineToolSuggestion> {
        require(goal.length <= 200 && '\u0000' !in goal)
        val words = Regex("[a-z0-9]+").findAll(goal.lowercase(java.util.Locale.ROOT)).map { it.value }.toList()
        if (words.isEmpty()) return emptyList()
        val normalized = " " + words.joinToString(" ") + " "
        return rules.mapNotNull { (tool, phrases) ->
            val matched = phrases.filter { normalized.contains(" $it ") }.maxByOrNull { it.length }
                ?: return@mapNotNull null
            OfflineToolSuggestion(tool, "Matched task wording: $matched")
        }.take(4)
    }
}
