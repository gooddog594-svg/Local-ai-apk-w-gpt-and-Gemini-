package com.localai.workspace

import java.io.FilterInputStream
import java.io.InputStream
import java.io.InterruptedIOException

internal class PluginResourceStop(message: String) : InterruptedIOException(message)

/** One budget across initialization, catalog pages, revalidation and results. */
internal class PluginSessionBudget(private val pause: () -> String?, private val limit: Int = 4 * 1024 * 1024) {
    private var remaining = limit

    fun checkReady() {
        pause()?.let { throw PluginResourceStop(it) }
        if (remaining < 0) throw PluginResourceStop("Session response limit reached.")
    }

    fun account(count: Int) {
        checkReady()
        if (count > remaining) {
            remaining = -1
            throw PluginResourceStop("Session response limit reached.")
        }
        if (count > 0) remaining -= count
    }

    fun guard(input: InputStream): InputStream = object : FilterInputStream(input) {
        override fun read(): Int {
            checkReady()
            return super.read().also { if (it >= 0) account(1) }
        }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            checkReady()
            return super.read(bytes, offset, length).also { account(it) }
        }
    }
}
