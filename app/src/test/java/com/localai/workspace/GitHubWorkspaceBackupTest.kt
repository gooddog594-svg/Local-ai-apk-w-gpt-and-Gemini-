package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class GitHubWorkspaceBackupTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val file = GitHubFile(target, "src/main.kt", "a".repeat(40), "old")
    private val snapshot = GitHubWorkspaceSnapshot(
        staged = listOf(GitHubStagedFile(file, "changed 🔧")),
        context = listOf(file),
        published = GitHubReviewBranch(target, "review", "b".repeat(40)),
        pullRequest = GitHubPullRequest(target.repository, 2)
    )
    private val password = "example passphrase".toCharArray()

    @Test fun encryptedRoundTripPreservesReviewAndEdits() {
        val bytes = GitHubWorkspaceBackup.encode(snapshot, password)
        assertEquals(snapshot, GitHubWorkspaceBackup.decode(bytes.inputStream(), password))
        assertThrows(Exception::class.java) { EncryptedChatBackup.decode(bytes.inputStream(), password) }
        assertThrows(Exception::class.java) { GitHubWorkspaceBackup.decode(bytes.inputStream(), "another password".toCharArray()) }
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { GitHubWorkspaceBackup.decode(bytes.inputStream(), password) }
    }

    @Test fun rejectsChatArchivesAndEmptyExports() {
        val chat = EncryptedChatBackup.encode(listOf("hello" to "Local"), password)
        assertThrows(IllegalArgumentException::class.java) { GitHubWorkspaceBackup.decode(chat.inputStream(), password) }
        assertThrows(IllegalArgumentException::class.java) { GitHubWorkspaceBackup.encode(GitHubWorkspaceSnapshot(), password) }
    }

    @Test fun refusesOverwritingAnySavedWork() {
        val empty = GitHubWorkspaceSnapshot()
        assertEquals(snapshot, GitHubWorkspaceBackup.forRestore(empty, snapshot))
        for (current in listOf(empty.copy(staged = snapshot.staged), empty.copy(context = snapshot.context),
            empty.copy(published = snapshot.published), snapshot)) {
            assertThrows(IllegalArgumentException::class.java) { GitHubWorkspaceBackup.forRestore(current, snapshot) }
        }
    }

    @Test fun oversizedBufferIsClearedOnRejection() {
        val buffer = ByteArray(ChatBackup.MAX_BYTES + 1) { 1 }
        assertThrows(IllegalArgumentException::class.java) { PasswordArchive(87).encode(buffer, password) }
        assertTrue(buffer.all { it.toInt() == 0 })
    }
}
