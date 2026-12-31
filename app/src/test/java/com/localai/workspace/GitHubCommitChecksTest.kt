package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GitHubCommitChecksTest {
    private val sha = "a".repeat(40)
    private fun check(id: Long, head: String = sha) = JSONObject().put("id", id).put("head_sha", head)
        .put("name", "Build").put("status", "completed").put("conclusion", "failure")
    private fun result(vararg items: JSONObject, total: Int = items.size) =
        JSONObject().put("total_count", total).put("check_runs", JSONArray(items.toList()))

    @Test fun usesImmutableHeadAndReadOnlyTransport() {
        val api = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                assertEquals("/repos/owner/repo/commits/$sha/check-runs?filter=latest&per_page=30", path)
                assertNull(body)
                return result(check(1), total = 45).toString()
            }
        })
        val checks = api.commitChecks(GitHubTarget("owner/repo", "main"), sha)
        assertEquals("failure", checks.items.single().conclusion)
        assertEquals(45, checks.total)
        assertTrue(checks.incomplete)
    }

    @Test fun rejectsWrongRevisionAndDuplicateIds() {
        assertTrue(runCatching { GitHubCommitChecks.parse(sha, result(check(1, "b".repeat(40)))) }.isFailure)
        assertTrue(runCatching { GitHubCommitChecks.parse(sha, result(check(1), check(1))) }.isFailure)
        assertTrue(runCatching { GitHubCommitChecks.parse(sha, result(check(1), total = 0)) }.isFailure)
    }

    @Test fun limitsPreviewAndPreservesPendingState() {
        val items = (1L..35L).map { check(it).put("status", "queued").put("conclusion", JSONObject.NULL) }
        val checks = GitHubCommitChecks.parse(sha, result(*items.toTypedArray()))
        assertEquals(30, checks.items.size)
        assertTrue(checks.incomplete)
        assertNull(checks.items.first().conclusion)
    }
}
