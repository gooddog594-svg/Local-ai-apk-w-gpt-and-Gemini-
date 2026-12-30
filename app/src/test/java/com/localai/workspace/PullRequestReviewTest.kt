package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PullRequestReviewTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val head = "a".repeat(40)
    private val base = "b".repeat(40)

    private fun snapshot(nextHead: String = head, nextBase: String = base) =
        GitHubRepository(object : GitHubTransport {
            var reads = 0
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                if (path.endsWith("/files?per_page=30")) {
                    assertEquals(1, reads)
                    return """[{"filename":"app.kt","status":"modified","patch":"+hello"}]"""
                }
                assertEquals("/repos/owner/repo/pulls/7", path)
                reads++
                return """{"number":7,"title":"Test","state":"open","changed_files":1,
                    "head":{"ref":"work","sha":"${if (reads == 1) head else nextHead}"},
                    "base":{"ref":"main","sha":"${if (reads == 1) base else nextBase}"}}"""
            }
        }).reviewSnapshot(target, 7)

    @Test fun rejectsChangesOnEitherSideOfDiff() {
        assertThrows(IllegalStateException::class.java) { snapshot(nextHead = "c".repeat(40)) }
        assertThrows(IllegalStateException::class.java) { snapshot(nextBase = "d".repeat(40)) }
    }

    @Test fun draftBoundsAndQuotesPatchWithoutSplittingEmoji() {
        val (details, files) = snapshot()
        val prefix = "+\"\n".padEnd(3999, 'x')
        val draft = pullRequestReviewDraft(target, details, files.single().copy(patch = prefix + "🔥rest"))
        val data = JSONObject(draft.substringAfterLast('\n'))
        assertEquals(head, data.getString("head"))
        assertEquals("app.kt", data.getString("path"))
        assertEquals(prefix, data.getString("patch"))
        assertTrue(draft.contains("shortened"))
        assertThrows(IllegalArgumentException::class.java) {
            pullRequestReviewDraft(target, details, files.single().copy(patch = null))
        }
    }
}
