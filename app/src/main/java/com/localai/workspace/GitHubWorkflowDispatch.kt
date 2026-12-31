package com.localai.workspace

import org.json.JSONObject

internal data class GitHubWorkflowDefinition(val id: Long, val name: String, val path: String, val state: String) {
    init {
        require(id > 0 && name.length in 1..200 && name.none { it.isISOControl() })
        validateGitHubPath(path)
        require(path.startsWith(".github/workflows/") && path.split('/').size == 3 &&
            (path.endsWith(".yml") || path.endsWith(".yaml"))) { "Invalid workflow path" }
        require(state.length in 1..64 && state.none { it.isISOControl() })
    }
}
internal data class GitHubWorkflowCatalog(val entries: List<GitHubWorkflowDefinition>, val more: Boolean)
internal data class GitHubWorkflowDispatch(val target: GitHubTarget, val workflow: GitHubWorkflowDefinition, val headSha: String)

internal fun parseGitHubWorkflow(item: JSONObject) = GitHubWorkflowDefinition(
    item.getLong("id"), item.getString("name"), item.getString("path"), item.getString("state"))
