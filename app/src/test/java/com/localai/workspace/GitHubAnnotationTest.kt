package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GitHubAnnotationTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val job = GitHubJobInfo(7, "build", "completed", "failure", emptyList())
    private val run = GitHubRunInfo(8, "Android", "completed", "failure")
    private fun api(runId: Long = 8, url: String = "https://api.github.com/repos/owner/repo/check-runs/9") =
        GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                return when (path) {
                    "/repos/owner/repo/actions/jobs/7" -> JSONObject().put("id", 7).put("run_id", runId).put("check_run_url", url).toString()
                    "/repos/owner/repo/check-runs/9/annotations?per_page=30" ->
                        """[{"path":"app/Main.kt","start_line":2,"end_line":3,"annotation_level":"failure","message":"test failed","raw_details":"private"},
                        {"path":"../bad","start_line":1,"end_line":1,"annotation_level":"warning","message":"bad path"},
                        {"path":"README.md","start_line":1,"end_line":1,"annotation_level":"notice","message":"${"a".repeat(1599)}🔥rest"}]"""
                    else -> throw AssertionError("Unexpected URL $path")
                }
            }
        })

    @Test fun fetchesOnlyMatchingCheckAndBoundsExcerpts() {
        val notes = api().jobAnnotations(target, 8, 7)
        assertEquals(2, notes.size)
        assertEquals("test failed", notes.first().excerpt)
        assertEquals(1599, notes.last().excerpt.length)
        assertTrue(notes.last().shortened)
        val data = JSONObject(GitHubAnnotationReview(target, run, job, notes).draft(setOf(0)).substringAfter('\n'))
        assertEquals(7L, data.getLong("job"))
        assertEquals(1, data.getJSONArray("annotations").length())
        assertFalse(data.toString().contains("raw_details") || data.toString().contains("private"))
    }

    @Test fun rejectsMismatchedRunAndUntrustedCheckUrls() {
        assertThrows(IllegalStateException::class.java) { api(runId = 10).jobAnnotations(target, 8, 7) }
        for (url in listOf("https://evil.example/check-runs/9", "https://api.github.com/repos/other/repo/check-runs/9",
            "https://api.github.com/repos/owner/repo/check-runs/9?extra")) {
            assertThrows(IllegalStateException::class.java) { api(url = url).jobAnnotations(target, 8, 7) }
        }
    }

    @Test fun requiresExplicitValidAnnotationSelections() {
        val review = GitHubAnnotationReview(target, run, job, api().jobAnnotations(target, 8, 7))
        assertThrows(IllegalArgumentException::class.java) { review.draft(emptySet()) }
        assertThrows(IllegalArgumentException::class.java) { review.draft(setOf(99)) }
    }
}
