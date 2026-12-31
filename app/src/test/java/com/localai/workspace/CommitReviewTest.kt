package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CommitReviewTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val sha = "a".repeat(40)
    private fun api(responseSha: String) = GitHubRepository(object : GitHubTransport {
        override fun request(method: String, path: String, body: JSONObject?): String {
            assertEquals("GET", method)
            assertEquals("/repos/owner/repo/commits/$sha?per_page=30", path)
            return """{"sha":"$responseSha","files":[{"filename":"one.kt","status":"modified","patch":"+hello"},
                {"filename":"icon.png","status":"added"},{"filename":"../bad","status":"modified"}]}"""
        }
    })

    @Test fun pinnedCommitDraftContainsOnlySelectedText() {
        val files = api(sha).commitFiles(target, sha)
        assertEquals(2, files.size)
        val commit = GitHubCommitInfo(sha, "title")
        val data = JSONObject(commitReviewDraft(target, commit, files.first()).substringAfterLast('\n'))
        assertEquals(sha, data.getString("commit"))
        assertEquals("one.kt", data.getString("path"))
        assertEquals("+hello", data.getString("patch"))
        assertFalse(data.has("pullRequest"))
        assertThrows(IllegalArgumentException::class.java) { commitReviewDraft(target, commit, files.last()) }
    }

    @Test fun refusesUnexpectedOrInvalidRevision() {
        assertThrows(IllegalStateException::class.java) { api("b".repeat(40)).commitFiles(target, sha) }
        assertThrows(IllegalArgumentException::class.java) { api(sha).commitFiles(target, "main") }
    }
}
