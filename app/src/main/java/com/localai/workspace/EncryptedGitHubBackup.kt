package com.localai.workspace

import java.io.InputStream

/** Export local staged changes and context only, never published metadata or credentials. */
internal object EncryptedGitHubBackup {
    const val MAX_BYTES = 8 * 1024 * 1024
    private val envelope = EncryptedBackupEnvelope(byteArrayOf(76, 65, 73, 71, 1), MAX_BYTES)

    private fun validate(snapshot: GitHubWorkspaceSnapshot): GitHubWorkspaceSnapshot {
        require(snapshot.published == null && snapshot.pullRequest == null)
        (snapshot.context + snapshot.staged.map { it.original }).forEach { file ->
            if (file.sha != null) require(file.sha.equals(WorkspaceReview.gitBlobHash(file.text), ignoreCase = true)) {
                "Original file content does not match its Git blob revision"
            }
        }
        return snapshot
    }

    fun encode(snapshot: GitHubWorkspaceSnapshot, password: CharArray): ByteArray {
        val portable = validate(snapshot.copy(published = null, pullRequest = null))
        val plain = GitHubWorkspaceCodec.encode(portable)
        return try { envelope.encode(plain, password) } finally { plain.fill(0) }
    }

    fun decode(input: InputStream, password: CharArray): GitHubWorkspaceSnapshot {
        val plain = envelope.decode(input, password)
        return try { validate(GitHubWorkspaceCodec.decode(plain)) } finally { plain.fill(0) }
    }

    fun canRestore(current: GitHubWorkspaceSnapshot, backup: GitHubWorkspaceSnapshot): Boolean =
        current == GitHubWorkspaceSnapshot() || current == backup
}
