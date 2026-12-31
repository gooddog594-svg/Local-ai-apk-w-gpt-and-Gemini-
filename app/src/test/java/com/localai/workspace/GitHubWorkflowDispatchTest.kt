package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GitHubWorkflowDispatchTest {
    private val target = GitHubTarget("owner/repo", "feature/test")
    private val sha = "a".repeat(40)
    private val item = GitHubWorkflowDefinition(12, "Android", ".github/workflows/android.yml", "active")

    private class Fake : GitHubTransport {
        var sha = "a".repeat(40)
        var name = "Android"
        var state = "active"
        var id = 12L
        var calls = mutableListOf<String>()
        var post: JSONObject? = null
        private fun workflow() = JSONObject().put("id", id).put("name", name)
            .put("path", ".github/workflows/android.yml").put("state", state)
        override fun request(method: String, path: String, body: JSONObject?): String {
            calls.add("$method $path")
            return when ("$method $path") {
                "GET /repos/owner/repo/actions/workflows?per_page=30" ->
                    JSONObject().put("total_count", 31).put("workflows", org.json.JSONArray().put(workflow())).toString()
                "GET /repos/owner/repo/actions/workflows/12" -> workflow().toString()
                "GET /repos/owner/repo/git/ref/heads/feature/test" ->
                    """{"ref":"refs/heads/feature/test","object":{"type":"commit","sha":"$sha"}}"""
                "POST /repos/owner/repo/actions/workflows/12/dispatches" -> {
                    check(post == null); post = requireNotNull(body); ""
                }
                else -> error("Unexpected request $method $path")
            }
        }
    }

    @Test fun catalogAndReviewAreReadOnlyThenDispatchRevalidates() {
        val fake = Fake()
        val repo = GitHubRepository(fake)
        val catalog = repo.workflowCatalog(target)
        assertTrue(catalog.more)
        assertEquals(listOf(item), catalog.entries)
        val review = repo.prepareWorkflowDispatch(target, item)
        assertEquals(sha, review.headSha)
        assertNull(fake.post)
        assertTrue(fake.calls.all { it.startsWith("GET ") })
        fake.calls.clear()
        repo.dispatchWorkflow(review)
        assertEquals(listOf("GET /repos/owner/repo/actions/workflows/12",
            "GET /repos/owner/repo/git/ref/heads/feature/test",
            "POST /repos/owner/repo/actions/workflows/12/dispatches"), fake.calls)
        assertEquals("feature/test", fake.post!!.getString("ref"))
        assertEquals(1, fake.post!!.length())
    }

    @Test fun changedBranchOrWorkflowNeedsNewReview() {
        val fake = Fake()
        val repo = GitHubRepository(fake)
        val review = repo.prepareWorkflowDispatch(target, item)
        fake.sha = "b".repeat(40)
        assertThrows(IllegalArgumentException::class.java) { repo.dispatchWorkflow(review) }
        fake.sha = sha
        fake.state = "disabled_manually"
        assertThrows(IllegalArgumentException::class.java) { repo.dispatchWorkflow(review) }
        fake.state = "active"
        fake.name = "Different"
        assertThrows(IllegalArgumentException::class.java) { repo.dispatchWorkflow(review) }
        fake.name = "Android"
        fake.id = 13
        assertThrows(IllegalArgumentException::class.java) { repo.dispatchWorkflow(review) }
        assertNull(fake.post)
        assertTrue(fake.calls.all { it.startsWith("GET ") })
    }

    @Test fun invalidMetadataAndInactiveSelectionAreRejected() {
        val fake = Fake()
        val repo = GitHubRepository(fake)
        assertThrows(IllegalArgumentException::class.java) { item.copy(path = "../workflow.yml") }
        assertThrows(IllegalArgumentException::class.java) { item.copy(id = 0) }
        assertThrows(IllegalArgumentException::class.java) { repo.prepareWorkflowDispatch(target, item.copy(state = "disabled_manually")) }
        assertTrue(fake.calls.isEmpty())
    }
}
