package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RunArtifactsTest {
    private val target = GitHubTarget("owner/repo", "main")
    private fun client(branch: String = "main", source: Long = 42) = GitHubRepository(object : GitHubTransport {
        override fun request(method: String, path: String, body: JSONObject?): String {
            assertEquals("GET", method)
            assertNull(body)
            return when (path) {
                "/repos/owner/repo/actions/runs/42" -> """{"id":42,"head_branch":"$branch","status":"completed"}"""
                "/repos/owner/repo/actions/runs/42/artifacts?per_page=30" ->
                    """{"total_count":31,"artifacts":[{"id":12,"workflow_run":{"id":$source},"name":"ARM64","size_in_bytes":5000000000,"expired":false},{"id":13,"name":"old","size_in_bytes":10,"expired":true}]}"""
                else -> error("Unexpected request")
            }
        }
    })
    @Test fun readsBoundedArtifactMetadata() {
        val page = client().workflowArtifacts(target, 42)
        assertTrue(page.more)
        assertEquals(5000000000L, page.items.first().bytes)
        assertTrue(page.items.last().expired)
    }
    @Test fun refusesWrongBranchOrRun() {
        assertThrows(IllegalArgumentException::class.java) { client("other").workflowArtifacts(target, 42) }
        assertThrows(IllegalArgumentException::class.java) { client(source = 7).workflowArtifacts(target, 42) }
    }
}
