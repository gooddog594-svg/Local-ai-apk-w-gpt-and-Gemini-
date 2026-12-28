package com.localai.workspace

import org.json.JSONObject

/** Conservative preview policy; annotations are claims by the server, not proof of behavior. */
internal object McpReview {
    fun isEligible(review: JSONObject): Boolean {
        val hints = review.optJSONObject("annotations") ?: return false
        return hints.opt("readOnlyHint") == true &&
            hints.opt("destructiveHint") == false &&
            hints.opt("openWorldHint") == false
    }

    /** Compare the complete displayed review, not just the tool name or input schema. */
    fun sameReview(previous: JSONObject, current: JSONObject): Boolean =
        sameValue(previous, current, 0)

    // JSON object member order is not significant; array order remains significant.
    private fun sameValue(a: Any?, b: Any?, depth: Int): Boolean {
        if (depth > 64) return false
        return when {
            a is JSONObject && b is JSONObject -> {
                if (a.length() != b.length()) return false
                val keys = a.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!b.has(key) || !sameValue(a.get(key), b.get(key), depth + 1)) return false
                }
                true
            }
            a is org.json.JSONArray && b is org.json.JSONArray ->
                a.length() == b.length() && (0 until a.length()).all {
                    sameValue(a.get(it), b.get(it), depth + 1)
                }
            a === JSONObject.NULL || b === JSONObject.NULL -> a === b
            else -> a == b
        }
    }
}
