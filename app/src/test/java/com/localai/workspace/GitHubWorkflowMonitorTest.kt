package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class GitHubWorkflowMonitorTest {
    private val target = GitHubTarget("owner/repo", "main")

    @Test fun refreshesExactRunIdAndBranch() {
        val repository = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                assertEquals("/repos/owner/repo/actions/runs/12", path)
                assertNull(body)
                return """{"id":12,"head_branch":"main","name":"Build","status":"completed","conclusion":"failure"}"""
            }
        })
        val run = repository.workflowRun(target, 12)
        assertEquals("failure", run.conclusion)
        assertEquals(12L, run.id)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRunFromUnexpectedBranch() {
        val repository = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String =
                """{"id":12,"head_branch":"other","name":"Build","status":"completed","conclusion":"success"}"""
        })
        repository.workflowRun(target, 12)
    }

    @Test fun diagnosisIsBoundedAndExplicitlyNotLogs() {
        val failed = GitHubJobInfo(1L, "Compile", "completed", "failure",
            listOf(GitHubJobStep("Kotlin compile", "completed", "failure")))
        val passed = GitHubJobInfo(2L, "Unrelated successful job", "completed", "success", emptyList())
        val draft = githubWorkflowDiagnosisDraft(target, GitHubRunInfo(12L, "Build", "completed", "failure"), listOf(failed, passed))
        assertTrue(draft.contains("Kotlin compile: failure"))
        assertTrue(draft.contains("not full logs"))
        assertFalse(draft.contains("Unrelated successful job"))
        assertTrue(draft.length <= 3500)
    }
}
