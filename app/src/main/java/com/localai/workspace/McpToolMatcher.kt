package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject

internal data class RecommendedMcpTool(val index: Int, val name: String, val matchedTerms: List<String>)

/** A local, explainable matcher for discovered tool metadata. Never invokes any tool. */
internal object McpToolMatcher {
    private val ignored = setOf("the", "and", "for", "to", "a", "an", "of", "in", "is", "with", "please", "can", "me", "my", "i", "this", "that", "tool")
    private fun words(value: String): Set<String> =
        Regex("[a-z0-9]{2,}").findAll(value.lowercase(java.util.Locale.ROOT)).map { it.value }
            .filter { it !in ignored }.take(100).toSet()

    private fun declaredReadOnly(tool: JSONObject): Boolean {
        val hints = tool.optJSONObject("annotations") ?: return false
        return hints.opt("readOnlyHint") == true && hints.opt("destructiveHint") == false && hints.opt("openWorldHint") == false
    }

    fun recommend(goal: String, tools: JSONArray): List<RecommendedMcpTool> {
        require(goal.length <= 200)
        val terms = words(goal).take(20).toSet()
        if (terms.isEmpty()) return emptyList()
        return (0 until minOf(tools.length(), 128)).mapNotNull { index ->
            val tool = tools.optJSONObject(index) ?: return@mapNotNull null
            if (!declaredReadOnly(tool)) return@mapNotNull null
            val name = tool.optString("name")
            if (name.isBlank() || name.length > 128) return@mapNotNull null
            val nameWords = words(name)
            val description = words(tool.optString("description").take(500))
            val matches = (terms intersect (nameWords + description)).sorted()
            if (matches.isEmpty()) return@mapNotNull null
            val score = 3 * (terms intersect nameWords).size + matches.size
            score to RecommendedMcpTool(index, name, matches)
        }.sortedWith(compareByDescending<Pair<Int, RecommendedMcpTool>> { it.first }.thenBy { it.second.index })
            .take(4).map { it.second }
    }

    /** Restore selection hints only; duplicate names are ambiguous and require manual selection. */
    fun restoreSelection(names: Set<String>, tools: JSONArray): Set<Int> {
        require(names.size <= 16)
        val grouped = (0 until minOf(tools.length(), 128)).mapNotNull { index ->
            val name = tools.optJSONObject(index)?.optString("name") ?: return@mapNotNull null
            if (name in names) name to index else null
        }.groupBy({ it.first }, { it.second })
        return grouped.values.filter { it.size == 1 }.map { it.single() }.toSet()
    }
}
