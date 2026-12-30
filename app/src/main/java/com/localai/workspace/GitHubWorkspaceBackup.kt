package com.localai.workspace

import java.io.InputStream

internal object GitHubWorkspaceBackup {
    private val archive = PasswordArchive(87) // LAIW version 1

    fun encode(snapshot: GitHubWorkspaceSnapshot, password: CharArray): ByteArray {
        require(snapshot != GitHubWorkspaceSnapshot()) { "Workspace is empty" }
        return archive.encode(GitHubWorkspaceCodec.encode(snapshot), password)
    }

    fun decode(input: InputStream, password: CharArray): GitHubWorkspaceSnapshot =
        archive.decode(input, password) { bytes ->
            GitHubWorkspaceCodec.decode(bytes).also { require(it != GitHubWorkspaceSnapshot()) }
        }

    fun forRestore(current: GitHubWorkspaceSnapshot, backup: GitHubWorkspaceSnapshot): GitHubWorkspaceSnapshot {
        require(current == GitHubWorkspaceSnapshot()) { "Workspace already contains saved work" }
        require(backup != GitHubWorkspaceSnapshot())
        return backup
    }
}
