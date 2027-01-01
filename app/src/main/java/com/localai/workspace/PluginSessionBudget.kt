package com.localai.workspace

import java.io.FilterInputStream
import java.io.InputStream
import java.io.InterruptedIOException

internal class PluginResourceStop(message: String) : InterruptedIOException(message)

internal enum class McpResourceProfile(val label: String, val responseBytes: Int, val requestBytes: Int, val posts: Int, val seconds: Long) {
    STANDARD("Standard", 4 * 1024 * 1024, 256 * 1024, 36, 75),
    CONSERVATIVE("Conservative", 1024 * 1024, 64 * 1024, 12, 35);

    companion object {
        fun fromSaved(value: String?) = entries.firstOrNull { it.name == value } ?: STANDARD
    }
}

internal data class PluginSessionUsage(val attemptedPosts: Int, val preparedBodyBytes: Int, val acceptedResponseBytes: Int) {
    fun summary() = "$attemptedPosts attempted POST requests · $preparedBodyBytes prepared request-body bytes · $acceptedResponseBytes accepted response-body bytes"
}

/** One budget across initialization, catalog pages, revalidation and results. */
internal class PluginSessionBudget(private val pause: () -> String?, private val limit: Int = 4 * 1024 * 1024,
                                   private val outboundLimit: Int = 256 * 1024, private val postLimit: Int = 36) {
    init { require(limit > 0 && outboundLimit > 0 && postLimit > 0) }
    private var remaining = limit
    private var prepared = 0
    private var posts = 0
    private var received = 0
    private var stopped: String? = null

    fun checkReady() {
        pause()?.let { throw PluginResourceStop(it) }
        stopped?.let { throw PluginResourceStop(it) }
    }

    private fun stop(reason: String): Nothing {
        stopped = reason
        throw PluginResourceStop(reason)
    }

    /** Reserve before any transport call. An attempted request is not refunded after failure. */
    fun beginPost(bytes: Int) {
        require(bytes >= 0)
        checkReady()
        if (posts >= postLimit) stop("Session request count limit reached.")
        if (bytes > outboundLimit - prepared) stop("Session request-body limit reached.")
        posts++
        prepared += bytes
    }

    fun account(count: Int) {
        checkReady()
        if (count > remaining) stop("Session response limit reached.")
        if (count > 0) {
            remaining -= count
            received += count
        }
    }

    fun usage() = PluginSessionUsage(posts, prepared, received)

    fun guard(input: InputStream): InputStream = object : FilterInputStream(input) {
        override fun read(): Int {
            checkReady()
            return super.read().also { if (it >= 0) account(1) }
        }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            checkReady()
            return super.read(bytes, offset, length).also { account(it) }
        }
        override fun skip(n: Long): Long {
            if (n <= 0) return 0
            val buffer = ByteArray(minOf(n, 8192L).toInt())
            var skipped = 0L
            while (skipped < n) {
                val count = read(buffer, 0, minOf(n - skipped, buffer.size.toLong()).toInt())
                if (count <= 0) break
                skipped += count
            }
            return skipped
        }
        override fun markSupported(): Boolean = false
        override fun mark(readlimit: Int) = Unit
        override fun reset(): Unit = throw java.io.IOException("Mark/reset unsupported on budgeted stream")
    }
}
