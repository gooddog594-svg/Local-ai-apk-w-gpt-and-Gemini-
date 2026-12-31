package com.localai.workspace

import java.io.InputStream
import java.security.MessageDigest

internal object FileIntegrity {
    private val hex = Regex("[0-9a-fA-F]{64}")

    fun expected(raw: String): String? = raw.trim().removePrefix("sha256:")
        .takeIf { hex.matches(it) }?.lowercase()

    fun releaseDigest(raw: String): String? =
        if (raw.startsWith("sha256:")) expected(raw) else null

    fun finish(digest: MessageDigest): String =
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }

    fun hash(input: InputStream, progress: (Long) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        var total = 0L
        var reported = 0L
        while (true) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("File check cancelled")
            val n = input.read(buffer)
            if (n < 0) break
            check(n > 0) { "File read stalled" }
            digest.update(buffer, 0, n)
            total += n
            if (total - reported >= 8L * 1024 * 1024) {
                progress(total)
                reported = total
            }
        }
        progress(total)
        return finish(digest)
    }

    fun progressLabel(bytes: Long, size: Long?): String {
        val copied = "%.1f MiB".format(bytes / 1048576.0)
        if (size == null || size <= 0) return copied
        return "$copied · ${(100.0 * bytes / size).toInt().coerceIn(0, 100)}%"
    }
}
