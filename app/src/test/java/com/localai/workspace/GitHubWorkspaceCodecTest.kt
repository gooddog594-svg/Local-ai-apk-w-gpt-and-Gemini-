package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class GitHubWorkspaceCodecTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val file = GitHubFile(target, "src/Hello.kt", "a".repeat(40), "old content\n")
    @Test fun roundTripKeepsOriginalRevisionAndNewFile() {
        val snapshot = GitHubWorkspaceSnapshot(
            listOf(GitHubStagedFile(file, "new content"), GitHubStagedFile(GitHubFile(target, "new.txt", null, ""), "new")),
            listOf(file.copy(text = "context excerpt")))
        val bytes = GitHubWorkspaceCodec.encode(snapshot)
        assertEquals(snapshot, GitHubWorkspaceCodec.decode(bytes))
        assertFalse(JSONObject(bytes.toString(Charsets.UTF_8)).has("token"))
    }
    @Test fun rejectsMixedBranches() {
        val snapshot = GitHubWorkspaceSnapshot(listOf(GitHubStagedFile(file, "new"),
            GitHubStagedFile(file.copy(target = GitHubTarget("owner/repo", "other")), "changed")))
        assertThrows(IllegalArgumentException::class.java) { GitHubWorkspaceCodec.encode(snapshot) }
    }
    @Test fun rejectsUnsupportedVersionAndInvalidPath() {
        assertThrows(IllegalArgumentException::class.java) {
            GitHubWorkspaceCodec.decode("""{"version":99,"staged":[],"context":[]}""".toByteArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            GitHubWorkspaceCodec.encode(GitHubWorkspaceSnapshot(context = listOf(file.copy(path = "../secret"))))
        }
    }
    @Test fun remembersPublishedReviewAndPullRequest() {
        val review = GitHubReviewBranch(target, "localai/review", "b".repeat(40))
        val snapshot = GitHubWorkspaceSnapshot(published = review, pullRequest = GitHubPullRequest(target.repository, 42))
        assertEquals(snapshot, GitHubWorkspaceCodec.decode(GitHubWorkspaceCodec.encode(snapshot)))
        assertThrows(IllegalArgumentException::class.java) {
            GitHubWorkspaceCodec.encode(snapshot.copy(pullRequest = GitHubPullRequest("other/repo", 42)))
        }
        assertEquals(GitHubWorkspaceSnapshot(), GitHubWorkspaceCodec.decode("""{"version":1,"staged":[],"context":[]}""".toByteArray()))
    }

    @Test fun emptyWorkspaceRoundTrips() {
        assertEquals(GitHubWorkspaceSnapshot(), GitHubWorkspaceCodec.decode(GitHubWorkspaceCodec.encode(GitHubWorkspaceSnapshot())))
    }
}
