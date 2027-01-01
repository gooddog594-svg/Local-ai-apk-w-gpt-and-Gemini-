package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GitHubWorkflowCancellationTest {
    private val target = GitHubTarget("owner/repo", "feature/test")
    private class Fake : GitHubTransport {
        val calls = mutableListOf<String>()
        var status = "queued"
        var attempt = 1
        var branch = "feature/test"
        var sha = "a".repeat(40)
        var id = 17L
        override fun request(method: String, path: String, body: JSONObject?): String {
            calls.add("$method $path")
            assertNull(body)
            return when ("$method $path") {
                "GET /repos/owner/repo/actions/runs/17" -> JSONObject().put("id", id)
                    .put("head_branch", branch).put("head_sha", sha).put("name", "Android")
                    .put("run_attempt", attempt).put("status", status)
                    .put("conclusion", if (status == "completed") "success" else JSONObject.NULL).toString()
                "POST /repos/owner/repo/actions/runs/17/cancel" -> ""
                else -> error("Unexpected request")
            }
        }
    }
    @Test fun reviewIsReadOnlyAndConfirmRechecksExactAttempt() {
        val fake = Fake()
        val repo = GitHubRepository(fake)
        val review = repo.prepareWorkflowCancellation(target, 17)
        assertEquals(1, review.attempt)
        assertEquals("a".repeat(40), review.headSha)
        assertEquals(listOf("GET /repos/owner/repo/actions/runs/17"), fake.calls)
        fake.status = "in_progress"
        repo.cancelWorkflow(review)
        assertEquals(listOf("GET /repos/owner/repo/actions/runs/17", "GET /repos/owner/repo/actions/runs/17",
            "POST /repos/owner/repo/actions/runs/17/cancel"), fake.calls)
    }
    @Test fun changedAttemptCommitBranchOrCompletedRunCannotBeCancelled() {
        val fake = Fake()
        val repo = GitHubRepository(fake)
        val review = repo.prepareWorkflowCancellation(target, 17)
        fake.attempt = 2
        assertThrows(IllegalArgumentException::class.java) { repo.cancelWorkflow(review) }
        fake.attempt = 1
        fake.sha = "b".repeat(40)
        assertThrows(IllegalArgumentException::class.java) { repo.cancelWorkflow(review) }
        fake.sha = review.headSha
        fake.branch = "main"
        assertThrows(IllegalArgumentException::class.java) { repo.cancelWorkflow(review) }
        fake.branch = target.branch
        fake.id = 18
        assertThrows(IllegalArgumentException::class.java) { repo.cancelWorkflow(review) }
        fake.id = 17
        fake.status = "completed"
        assertThrows(IllegalArgumentException::class.java) { repo.cancelWorkflow(review) }
        assertTrue(fake.calls.all { it.startsWith("GET ") })
    }
    @Test fun unknownStateAndInvalidAttemptAreRefused() {
        val fake = Fake()
        val repo = GitHubRepository(fake)
        fake.status = "unexpected"
        assertThrows(IllegalArgumentException::class.java) { repo.prepareWorkflowCancellation(target, 17) }
        fake.status = "queued"
        fake.attempt = 0
        assertThrows(IllegalArgumentException::class.java) { repo.prepareWorkflowCancellation(target, 17) }
        assertFalse(canCancelGitHubRun("completed"))
        assertTrue(fake.calls.all { it.startsWith("GET ") })
    }
}
