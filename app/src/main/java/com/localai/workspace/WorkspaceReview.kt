package com.localai.workspace

import java.security.MessageDigest

/** A deterministic, local-only review of the saved staging/context snapshot. */
internal object WorkspaceReview {
    const val TITLE = "Review saved GitHub workspace"
    const val STEPS = 4

    private fun digest(algorithm: String, bytes: ByteArray): String =
        MessageDigest.getInstance(algorithm).digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    fun fingerprint(snapshot: GitHubWorkspaceSnapshot): String =
        digest("SHA-256", GitHubWorkspaceCodec.encode(snapshot))

    fun gitBlobHash(text: String): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val header = "blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8)
        return digest("SHA-1", header + bytes)
    }

    private fun matches(file: GitHubFile): Boolean =
        file.sha?.equals(gitBlobHash(file.text), ignoreCase = true) == true

    fun step(snapshot: GitHubWorkspaceSnapshot, index: Int): String = when (index) {
        0 -> {
            val mismatches = snapshot.context.count { !matches(it) }
            "Context: ${snapshot.context.size} cached files; $mismatches missing or mismatched original hashes."
        }
        1 -> {
            val added = snapshot.staged.count { it.original.sha == null }
            val mismatches = snapshot.staged.count { it.original.sha != null && !matches(it.original) }
            "Staging: ${snapshot.staged.size} files; $added new; $mismatches cached original hash mismatches."
        }
        2 -> {
            val unchanged = snapshot.staged.count { it.original.sha != null && it.replacement == it.original.text }
            val whitespace = snapshot.staged.count { file ->
                file.replacement.lineSequence().any { it.endsWith(' ') || it.endsWith('\t') }
            }
            "Text checks: $unchanged unchanged replacements; $whitespace files containing trailing whitespace."
        }
        3 -> {
            val bytes = snapshot.staged.sumOf { it.replacement.toByteArray(Charsets.UTF_8).size.toLong() }
            "Summary: $bytes replacement bytes. Local integrity review only; no network, compiler, AI, or remote checks run."
        }
        else -> error("Invalid review step")
    }
}
