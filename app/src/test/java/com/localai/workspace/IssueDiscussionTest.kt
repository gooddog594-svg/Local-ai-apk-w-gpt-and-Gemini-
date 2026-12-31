package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IssueDiscussionTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val issue = GitHubIssueInfo(7, "Title", "Description")
    private val notes = (1L..4L).map { GitHubIssueComment(it, "user", "message $it", false) }

    @Test fun readsOnlyBoundedTextComments() {
        val api = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                assertEquals("/repos/owner/repo/issues/7/comments?per_page=30", path)
                return """[{"id":5,"body":null},{"id":6,"body":"${"a".repeat(1999)}🔥text","user":{"login":"alice"}}]"""
            }
        })
        val note = api.issueComments(target, 7).single()
        assertEquals("alice", note.author)
        assertEquals(1999, note.excerpt.length)
        assertTrue(note.shortened)
        assertThrows(IllegalArgumentException::class.java) { api.issueComments(target, 0) }
    }

    @Test fun includesOnlySelectedCommentsInSourceOrder() {
        val draft = GitHubIssueDiscussion(target, issue, notes).draft(setOf(3L, 1L))
        val comments = JSONObject(draft.substringAfter('\n')).getJSONArray("selectedComments")
        assertEquals(2, comments.length())
        assertEquals(1L, comments.getJSONObject(0).getLong("id"))
        assertEquals(3L, comments.getJSONObject(1).getLong("id"))
        assertFalse(draft.contains("message 2"))
    }

    @Test fun rejectsMissingEmptyOrExcessSelections() {
        val thread = GitHubIssueDiscussion(target, issue, notes)
        for (ids in listOf(emptySet<Long>(), setOf(9L), setOf(1L, 2L, 3L, 4L))) {
            assertThrows(IllegalArgumentException::class.java) { thread.draft(ids) }
        }
    }
}
