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
        previous.toString() == current.toString()
}
