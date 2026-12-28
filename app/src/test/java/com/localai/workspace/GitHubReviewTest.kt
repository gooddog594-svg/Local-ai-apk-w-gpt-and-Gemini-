package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GitHubReviewTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val old = "a".repeat(40)
    private val parent = "b".repeat(40)
    private val tree = "c".repeat(40)
    private val newTree = "d".repeat(40)
    private val commit = "e".repeat(40)
    private val file = GitHubFile(target, "a.kt", old, "before")
    private val changes = listOf(GitHubStagedFile(file, "after"), GitHubStagedFile(GitHubFile(target, "b.kt", null, ""), "new file"))

    @Test fun changeSetReplacesSameFileAndRejectsMixedBranches() {
        val first = stageGitHubFile(emptyList(), changes[0])
        val updated = stageGitHubFile(first, GitHubStagedFile(file, "again"))
        assertEquals(1, updated.size)
        assertEquals("again", updated.single().replacement)
        assertThrows(IllegalArgumentException::class.java) {
            stageGitHubFile(updated, GitHubStagedFile(file.copy(target = GitHubTarget("owner/repo", "other")), "x"))
        }
    }

    @Test fun multiFileContextIsBoundedAndIdentifiesFiles() {
        val context = addGitHubContext(listOf(file), file.copy(path = "b.kt", text = "x".repeat(10000)))
        val draft = githubContextDraft(context, 1000)
        assertTrue(draft.length <= 1000)
        assertTrue(draft.contains("File: a.kt"))
        assertTrue(draft.contains("File: b.kt"))
        assertTrue(draft.contains("Excerpt truncated"))
    }

    @Test fun changedRegionPreviewShowsBothSides() {
        val preview = githubDiffPreview("same\nold\nend", "same\nnew\nend")
        assertEquals(listOf("old"), preview.removed)
        assertEquals(listOf("new"), preview.added)
        assertFalse(preview.omitted)
    }

    private fun fake(actualSha: String = old, moved: Boolean = false, writes: MutableList<String>): GitHubTransport =
        object : GitHubTransport {
            var headReads = 0
            override fun request(method: String, path: String, body: JSONObject?): String {
                val suffix = path.removePrefix("/repos/owner/repo/git")
                if (method == "POST") writes.add(suffix)
                return when (suffix) {
                    "/ref/heads/main" -> {
                        headReads++
                        JSONObject().put("object", JSONObject().put("sha", if (moved && headReads > 1) old else parent)).toString()
                    }
                    "/commits/$parent" -> JSONObject().put("tree", JSONObject().put("sha", tree)).toString()
                    "/trees/$tree" -> JSONObject().put("truncated", false).put("tree", JSONArray()
                        .put(JSONObject().put("path", "a.kt").put("type", "blob").put("mode", "100755").put("sha", actualSha))).toString()
                    "/trees" -> {
                        val payload = requireNotNull(body)
                        assertEquals(tree, payload.getString("base_tree"))
                        val entries = payload.getJSONArray("tree")
                        assertEquals(2, entries.length())
                        assertEquals("100755", entries.getJSONObject(0).getString("mode"))
                        assertEquals("100644", entries.getJSONObject(1).getString("mode"))
                        assertEquals("after", entries.getJSONObject(0).getString("content"))
                        JSONObject().put("sha", newTree).toString()
                    }
                    "/commits" -> {
                        val payload = requireNotNull(body)
                        assertEquals(parent, payload.getJSONArray("parents").getString(0))
                        assertEquals(newTree, payload.getString("tree"))
                        JSONObject().put("sha", commit).toString()
                    }
                    "/refs" -> {
                        val payload = requireNotNull(body)
                        assertEquals("refs/heads/localai/review", payload.getString("ref"))
                        assertEquals(commit, payload.getString("sha"))
                        JSONObject().put("ref", "refs/heads/localai/review").put("object", JSONObject().put("sha", commit)).toString()
                    }
                    else -> error("Unexpected API path: $path")
                }
            }
        }

    @Test fun multipleFilesPublishOneCommitToNewBranch() {
        val writes = mutableListOf<String>()
        val result = GitHubReviewPublisher(fake(writes = writes)).publish(changes, "localai/review", "update")
        assertEquals(commit, result.commitSha)
        assertEquals(listOf("/trees", "/commits", "/refs"), writes)
    }

    @Test fun staleFileBlocksAllWrites() {
        val writes = mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            GitHubReviewPublisher(fake(actualSha = parent, writes = writes)).publish(changes, "localai/review", "update")
        }
        assertTrue(writes.isEmpty())
    }

    @Test fun movingSourceBranchNeverPublishesReviewRef() {
        val writes = mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            GitHubReviewPublisher(fake(moved = true, writes = writes)).publish(changes, "localai/review", "update")
        }
        assertEquals(listOf("/trees", "/commits"), writes)
    }

    @Test fun opensDraftPullRequestWithoutMerging() {
        val calls = mutableListOf<String>()
        val transport = object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                calls.add("$method $path")
                if (method == "GET") return JSONObject().put("object", JSONObject().put("sha", commit)).toString()
                val payload = requireNotNull(body)
                assertEquals("localai/review", payload.getString("head"))
                assertEquals("main", payload.getString("base"))
                assertEquals("Change title", payload.getString("title"))
                assertEquals("Description", payload.getString("body"))
                assertTrue(payload.getBoolean("draft"))
                return JSONObject().put("number", 42).toString()
            }
        }
        val result = GitHubReviewPublisher(transport).openPullRequest(GitHubReviewBranch(target, "localai/review", commit), "Change title", "Description")
        assertEquals("https://github.com/owner/repo/pull/42", result.url)
        assertEquals(listOf("GET /repos/owner/repo/git/ref/heads/localai/review", "POST /repos/owner/repo/pulls"), calls)
    }

    @Test fun changedReviewBranchBlocksPullRequest() {
        val transport = object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                return JSONObject().put("object", JSONObject().put("sha", old)).toString()
            }
        }
        assertThrows(IllegalStateException::class.java) {
            GitHubReviewPublisher(transport).openPullRequest(GitHubReviewBranch(target, "localai/review", commit), "Change title", "")
        }
    }

    @Test fun preflightReportsConflictAndNeverWrites() {
        val writes = mutableListOf<String>()
        val result = GitHubReviewPublisher(fake(actualSha = parent, writes = writes)).preflight(changes)
        assertEquals(parent, result.parent)
        assertEquals(GitHubStageState.CHANGED, result.files[0].state)
        assertEquals(GitHubStageState.READY, result.files[1].state)
        assertTrue(writes.isEmpty())
    }

    @Test fun preflightRejectsMovingHead() {
        val writes = mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            GitHubReviewPublisher(fake(moved = true, writes = writes)).preflight(changes)
        }
        assertTrue(writes.isEmpty())
    }

    @Test fun nonOverlappingChangesMergeAndTouchingChangesDoNot() {
        val base = "one\ntwo\nthree\nfour"
        assertEquals("ONE\ntwo\nthree\nFOUR", githubRebaseSuggestion(base, "ONE\ntwo\nthree\nfour", "one\ntwo\nthree\nFOUR"))
        assertNull(githubRebaseSuggestion(base, "ONE\ntwo\nthree\nfour", "one\nTWO\nthree\nfour"))
        assertNull(githubRebaseSuggestion(base, "ONE\ntwo\nthree\nfour", "different\ntwo\nthree\nfour"))
        assertEquals("remote", githubRebaseSuggestion("base", "base", "remote"))
    }

    @Test fun rebaseVerifiesBlobAndDoesNotReplaceAnEditedStage() {
        val base = "a\nb\nc\nd"
        val original = GitHubFile(target, "a.kt", githubBlobSha(base), base)
        val staged = GitHubStagedFile(original, "A\nb\nc\nd")
        val remoteText = "a\nb\nc\nD"
        val remote = original.copy(text = remoteText, sha = githubBlobSha(remoteText))
        val candidate = githubRebaseCandidate(staged, remote)
        val suggestion = requireNotNull(candidate.suggestion)
        assertEquals("A\nb\nc\nD", suggestion)
        val next = githubApplyRebase(listOf(staged), candidate, suggestion).single()
        assertEquals(remote, next.original)
        assertEquals(suggestion, next.replacement)
        assertTrue(githubApplyRebase(listOf(staged), candidate, remoteText).isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            githubApplyRebase(listOf(staged.copy(replacement = "different")), candidate, suggestion)
        }
        assertThrows(IllegalArgumentException::class.java) {
            githubRebaseCandidate(staged, remote.copy(text = "broken"))
        }
    }

    @Test fun sourceBranchCannotBePublishedOver() {
        val writes = mutableListOf<String>()
        assertThrows(IllegalArgumentException::class.java) {
            GitHubReviewPublisher(fake(writes = writes)).publish(changes, "main", "update")
        }
        assertTrue(writes.isEmpty())
    }
}
