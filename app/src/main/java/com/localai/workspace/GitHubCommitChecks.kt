package com.localai.workspace

import org.json.JSONObject

internal data class GitHubCommitCheck(val id: Long, val name: String, val status: String, val conclusion: String?)

internal data class GitHubCommitChecks(val sha: String, val total: Int, val items: List<GitHubCommitCheck>) {
    val incomplete: Boolean get() = items.size < total

    companion object {
        fun parse(sha: String, result: JSONObject): GitHubCommitChecks {
            require(sha.matches(Regex("[0-9a-fA-F]{40}")))
            val checks = result.getJSONArray("check_runs")
            val total = result.getInt("total_count")
            require(total >= checks.length() && total >= 0)
            val ids = mutableSetOf<Long>()
            val items = (0 until minOf(checks.length(), 30)).map { index ->
                val item = checks.getJSONObject(index)
                require(item.getString("head_sha").equals(sha, ignoreCase = true)) { "Check belongs to another revision" }
                val id = item.getLong("id")
                require(id > 0 && ids.add(id)) { "Invalid or duplicate check" }
                GitHubCommitCheck(id, item.getString("name").take(160), item.getString("status").take(64),
                    if (item.isNull("conclusion")) null else item.getString("conclusion").take(64))
            }
            return GitHubCommitChecks(sha, total, items)
        }
    }
}
