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

    @Test fun binaryAndOversizedContentAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { validateGitHubText("a\u0000b") }
        assertThrows(IllegalArgumentException::class.java) { validateGitHubText("x".repeat(GITHUB_FILE_LIMIT + 1)) }
    }
}
