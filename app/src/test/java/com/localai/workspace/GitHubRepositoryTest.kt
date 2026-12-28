package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class GitHubRepositoryTest {
    private val target = GitHubTarget("owner/repo", "feature/test")
    private val originalSha = "a".repeat(40)
    private val nextSha = "b".repeat(40)
    private val commitSha = "c".repeat(40)

    @Test fun targetEncodesPathAndBranchAndRejectsTraversal() {
        assertEquals("/repos/owner/repo/contents/src/a%20b.kt?ref=feature%2Ftest",
            target.contentsPath("src/a b.kt", true))
        assertThrows(IllegalArgumentException::class.java) { target.contentsPath("../secret", true) }
        assertThrows(IllegalArgumentException::class.java) { GitHubTarget("https://example.org/repo", "main") }
        assertThrows(IllegalArgumentException::class.java) { GitHubTarget("owner/repo", "../main") }
    }

    @Test fun pullAndPushUseOriginalRevisionAndExplicitBranch() {
        val content = "hello"
        val transport = object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                if (method == "GET") {
                    assertEquals("/repos/owner/repo/contents/src/a.kt?ref=feature%2Ftest", path)
                    return JSONObject().put("type", "file").put("encoding", "base64")
                        .put("path", "src/a.kt").put("size", 5).put("sha", originalSha)
                        .put("content", Base64.getEncoder().encodeToString(content.toByteArray())).toString()
                }
                assertEquals("PUT", method)
                assertEquals("/repos/owner/repo/contents/src/a.kt", path)
                val payload = requireNotNull(body)
                assertEquals(originalSha, payload.getString("sha"))
                assertEquals("feature/test", payload.getString("branch"))
                assertEquals("update", payload.getString("message"))
                assertEquals("hello again", String(Base64.getDecoder().decode(payload.getString("content")), Charsets.UTF_8))
                return JSONObject().put("content", JSONObject().put("sha", nextSha))
                    .put("commit", JSONObject().put("sha", commitSha)).toString()
            }
        }
        val repo = GitHubRepository(transport)
        val file = repo.pull(target, "src/a.kt")
        assertEquals(content, file.text)
        val result = repo.push(file, "hello again", "update")
        assertEquals(commitSha, result.sha)
        assertEquals(nextSha, result.file.sha)
    }

    @Test fun createOmitsShaAndNoopDoesNotCallRemote() {
        var calls = 0
        val repo = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                calls++
                assertEquals("PUT", method)
                assertFalse(requireNotNull(body).has("sha"))
                return JSONObject().put("content", JSONObject().put("sha", nextSha))
                    .put("commit", JSONObject().put("sha", commitSha)).toString()
            }
        })
        assertThrows(IllegalArgumentException::class.java) {
            repo.push(GitHubFile(target, "a.txt", originalSha, "same"), "same", "no change")
        }
        assertEquals(0, calls)
        repo.push(GitHubFile(target, "new.txt", null, ""), "new", "create")
        assertEquals(1, calls)
    }

    @Test fun onlyOneCompleteCodeFenceCanBeStaged() {
        assertEquals("val x = 1\n", githubReplacementFromReply("Proposed:\n```kotlin\nval x = 1\n```"))
        assertNull(githubReplacementFromReply("No code"))
        assertNull(githubReplacementFromReply("```kt\nval x = 1"))
        assertNull(githubReplacementFromReply("```kt\nx\n```\n```kt\ny\n```"))
    }

    @Test fun activityUsesSelectedBranchAndValidatedIds() {
        val repo = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                assertNull(body)
                return when (path) {
                    "/repos/owner/repo" -> """{"default_branch":"develop"}"""
                    "/repos/owner/repo/branches?per_page=100" -> """[{"name":"feature/test","protected":true}]"""
                    "/repos/owner/repo/commits?per_page=20&sha=feature%2Ftest" -> """[{"sha":"$commitSha","commit":{"message":"First line\nMore details"}}]"""
                    "/repos/owner/repo/pulls?state=open&per_page=20&base=feature%2Ftest" -> """[{"number":12,"title":"Review","draft":true}]"""
                    "/repos/owner/repo/actions/runs?per_page=20&branch=feature%2Ftest" -> """{"workflow_runs":[{"id":123,"name":"Android","status":"completed","conclusion":"success"},{"id":124,"name":"Android","status":"queued","conclusion":null}]}"""
                    else -> error("Unexpected path $path")
                }
            }
        })
        assertEquals("develop", repo.defaultBranch("owner/repo"))
        assertEquals(GitHubBranchInfo("feature/test", true), repo.branches("owner/repo").single())
        assertEquals(GitHubCommitInfo(commitSha, "First line"), repo.recentCommits(target).single())
        assertEquals(GitHubPrInfo(12, "Review", true), repo.openPullRequests(target).single())
        val runs = repo.workflowRuns(target)
        assertEquals("success", runs.first().conclusion)
        assertNull(runs.last().conclusion)
    }

    @Test fun pathSearchUsesImmutableTreeAndExcludesSymlinks() {
        val repo = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                return when (path) {
                    "/repos/owner/repo/git/ref/heads/feature/test" -> """{"object":{"sha":"$commitSha"}}"""
                    "/repos/owner/repo/git/commits/$commitSha" -> """{"tree":{"sha":"$nextSha"}}"""
                    "/repos/owner/repo/git/trees/$nextSha?recursive=1" -> """{"truncated":true,"tree":[{"type":"blob","mode":"100644","size":12,"path":"src/Hello.kt"},{"type":"blob","mode":"120000","size":12,"path":"src/Link.kt"},{"type":"blob","mode":"100644","size":999999,"path":"src/Large.kt"},{"type":"blob","mode":"100644","size":1,"path":"README.md"}]}"""
                    else -> error("Unexpected path $path")
                }
            }
        })
        val result = repo.searchPaths(target, ".kt")
        assertEquals(listOf("src/Hello.kt"), result.paths)
        assertTrue(result.incomplete)
    }

    @Test fun workflowJobsAndRetryUseVerifiedRun() {
        val calls = mutableListOf<String>()
        val repo = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                calls.add("$method $path")
                return when (path) {
                    "/repos/owner/repo/actions/runs/123/jobs?per_page=30&filter=latest" -> """{"jobs":[{"id":88,"name":"Build","status":"completed","conclusion":"failure","steps":[{"name":"Compile","status":"completed","conclusion":"failure"}]}]}"""
                    "/repos/owner/repo/actions/runs/123" -> """{"id":123,"head_branch":"feature/test","status":"completed","conclusion":"failure"}"""
                    "/repos/owner/repo/actions/runs/123/rerun-failed-jobs" -> { assertEquals("POST", method); "" }
                    else -> error("Unexpected path $path")
                }
            }
        })
        assertEquals("failure", repo.workflowJobs(target, 123).single().steps.single().conclusion)
        repo.retryWorkflow(target, 123, false)
        assertTrue(calls.last().startsWith("POST "))
        val count = calls.size
        assertThrows(IllegalStateException::class.java) { repo.retryWorkflow(target, 123, true) }
        assertEquals(count + 1, calls.size)
        assertTrue(calls.last().startsWith("GET "))
    }

    @Test fun pullRequestDetailsAndFilesAreReadOnlyAndBounded() {
        val repo = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                return when (path) {
                    "/repos/owner/repo/pulls/12" -> """{"number":12,"title":"Review","body":null,"state":"open","draft":true,"base":{"ref":"main"},"head":{"ref":"feature/test","sha":"$commitSha"},"mergeable":null,"changed_files":2}"""
                    "/repos/owner/repo/pulls/12/files?per_page=30" -> """[{"filename":"a.kt","status":"modified","additions":1,"deletions":2,"patch":"+hello"},{"filename":"asset.png","status":"added","additions":0,"deletions":0}]"""
                    else -> error("Unexpected path $path")
                }
            }
        })
        val details = repo.pullRequestDetails(target, 12)
        assertNull(details.mergeable)
        assertTrue(details.draft)
        assertEquals(commitSha, details.headSha)
        val files = repo.pullRequestFiles(target, 12)
        assertEquals("+hello", files.first().patch)
        assertNull(files.last().patch)
    }

    @Test fun binaryAndOversizedContentAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { validateGitHubText("a\u0000b") }
        assertThrows(IllegalArgumentException::class.java) { validateGitHubText("x".repeat(GITHUB_FILE_LIMIT + 1)) }
    }
}
