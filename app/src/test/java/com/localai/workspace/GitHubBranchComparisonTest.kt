package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GitHubBranchComparisonTest {
    private val base = GitHubTarget("owner/repo", "main")
    private val baseSha = "a".repeat(40)
    private val headSha = "b".repeat(40)
    private fun ref(branch: String, sha: String) = JSONObject().put("ref", "refs/heads/$branch")
        .put("object", JSONObject().put("type", "commit").put("sha", sha)).toString()

    private fun comparison(baseRevision: String = baseSha, headRevision: String = headSha) = JSONObject()
        .put("base_commit", JSONObject().put("sha", baseRevision))
        .put("merge_base_commit", JSONObject().put("sha", baseSha))
        .put("status", "ahead").put("ahead_by", 1).put("behind_by", 0).put("total_commits", 1)
        .put("commits", JSONArray().put(JSONObject().put("sha", headRevision).put("commit", JSONObject().put("message", "change"))))
        .put("files", JSONArray().put(JSONObject().put("filename", "a.kt").put("status", "modified")
            .put("additions", 1).put("deletions", 0).put("patch", "+selected change"))
            .put(JSONObject().put("filename", "private.kt").put("status", "modified").put("patch", "+hidden change")))

    private fun repo(response: JSONObject = comparison(), calls: MutableList<String> = mutableListOf()) =
        GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                assertNull(body)
                calls.add(path)
                return when (path) {
                    "/repos/owner/repo/git/ref/heads/main" -> ref("main", baseSha)
                    "/repos/owner/repo/git/ref/heads/feature/test" -> ref("feature/test", headSha)
                    "/repos/owner/repo/compare/$baseSha...$headSha?per_page=30" -> response.toString()
                    else -> error("Unexpected path $path")
                }
            }
        })

    @Test fun pinsBothBranchRevisionsAndPreparesSelectedPatchOnly() {
        val calls = mutableListOf<String>()
        val result = repo(calls = calls).compareBranches(base, "feature/test")
        assertEquals(3, calls.size)
        assertEquals(baseSha, result.baseSha)
        assertEquals(headSha, result.headSha)
        assertEquals(1, result.ahead)
        assertEquals(2, result.reportedFiles)
        val draft = result.draft(result.files.first())
        assertTrue(draft.contains("selected change"))
        assertTrue(draft.contains(headSha))
        assertFalse(draft.contains("hidden change"))
    }

    @Test fun rejectsMismatchedRevisionsAndInvalidBranch() {
        assertTrue(runCatching { repo(comparison(baseRevision = headSha)).compareBranches(base, "feature/test") }.isFailure)
        assertTrue(runCatching { repo(comparison(headRevision = baseSha)).compareBranches(base, "feature/test") }.isFailure)
        assertTrue(runCatching { repo().compareBranches(base, "../bad") }.isFailure)
        assertTrue(runCatching { repo().compareBranches(base, "main") }.isFailure)
    }

    @Test fun incompleteCommitPageIsNotMisrepresentedAsComplete() {
        val response = comparison().put("total_commits", 40).put("ahead_by", 40)
        val result = repo(response).compareBranches(base, "feature/test")
        assertEquals(40, result.totalCommits)
        assertEquals(1, result.commits.size)
    }
}
