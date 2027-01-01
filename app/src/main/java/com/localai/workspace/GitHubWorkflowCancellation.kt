package com.localai.workspace

internal data class GitHubWorkflowCancellation(val target: GitHubTarget, val runId: Long, val attempt: Int,
                                                val headSha: String, val name: String, val status: String) {
    fun matches(current: GitHubWorkflowCancellation): Boolean =
        target == current.target && runId == current.runId && attempt == current.attempt &&
            headSha == current.headSha && name == current.name
}

internal fun canCancelGitHubRun(status: String): Boolean =
    status in setOf("queued", "in_progress", "waiting", "requested", "pending")
