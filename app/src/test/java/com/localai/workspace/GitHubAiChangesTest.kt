package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class GitHubAiChangesTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val first = GitHubFile(target, "first.txt", githubBlobSha("hello\n"), "hello\n")
    private val second = GitHubFile(target, "second.txt", githubBlobSha("world\n"), "world\n")
    private fun reply(json: String) = "```json\n$json\n```"

    @Test fun gitBlobIdentityMatchesKnownGitValue() {
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", first.sha)
    }
    @Test fun stagesMultipleSelectedOriginalsWithoutRemoteWrites() {
        val changes = githubChangesFromReply(reply("""{"changes":[{"path":"first.txt","content":"new first"},{"path":"second.txt","content":"new second"}]}"""), listOf(first, second), emptyList())
        assertEquals(listOf(first, second), changes.map { it.original })
        assertEquals(listOf("new first", "new second"), changes.map { it.replacement })
    }
    @Test fun refusesUnknownPathAndUnverifiedContext() {
        assertThrows(IllegalArgumentException::class.java) {
            githubChangesFromReply(reply("""{"changes":[{"path":"other.txt","content":"new"}]}"""), listOf(first), emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            githubChangesFromReply(reply("""{"changes":[{"path":"first.txt","content":"new"}]}"""), listOf(first.copy(text = "edited")), emptyList())
        }
    }
    @Test fun refusesDuplicateAndExistingStage() {
        assertThrows(IllegalArgumentException::class.java) {
            githubChangesFromReply(reply("""{"changes":[{"path":"first.txt","content":"new"},{"path":"first.txt","content":"another"}]}"""), listOf(first), emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            githubChangesFromReply(reply("""{"changes":[{"path":"first.txt","content":"new"}]}"""), listOf(first), listOf(GitHubStagedFile(first, "prior")))
        }
    }
    @Test fun fullContextMustFit() {
        assertTrue(githubFullContextFits(listOf(first, second)))
        val long = "x".repeat(4500)
        val oversized = first.copy(text = long, sha = githubBlobSha(long))
        assertFalse(githubFullContextFits(listOf(oversized)))
        assertThrows(IllegalArgumentException::class.java) {
            githubChangesFromReply(reply("""{"changes":[{"path":"first.txt","content":"new"}]}"""), listOf(oversized), emptyList())
        }
    }
}
