package com.localai.workspace

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class EncryptedGitHubBackupTest {
    private val target = GitHubTarget("example/repository", "main")
    private val original = GitHubFile(target, "README.md", WorkspaceReview.gitBlobHash("old"), "old")
    private val snapshot = GitHubWorkspaceSnapshot(listOf(GitHubStagedFile(original, "new")), listOf(original))
    private val secret = "test workspace passphrase".toCharArray()
    @Test fun roundTripAndConflictPolicy() {
        val encoded = EncryptedGitHubBackup.encode(snapshot, secret)
        val decoded = EncryptedGitHubBackup.decode(ByteArrayInputStream(encoded), secret)
        assertEquals(snapshot, decoded)
        assertTrue(EncryptedGitHubBackup.canRestore(GitHubWorkspaceSnapshot(), decoded))
        assertTrue(EncryptedGitHubBackup.canRestore(snapshot, decoded))
        assertFalse(EncryptedGitHubBackup.canRestore(snapshot.copy(staged = emptyList()), decoded))
        assertTrue(runCatching { EncryptedGitHubBackup.decode(ByteArrayInputStream(encoded), "wrong passphrase".toCharArray()) }.isFailure)
        assertTrue(runCatching { EncryptedChatBackup.decode(ByteArrayInputStream(encoded), secret) }.isFailure)
    }

    @Test fun mismatchedOriginalHashRejected() {
        val invalid = snapshot.copy(context = listOf(original.copy(text = "different")))
        assertTrue(runCatching { EncryptedGitHubBackup.encode(invalid, secret) }.isFailure)
    }
}
