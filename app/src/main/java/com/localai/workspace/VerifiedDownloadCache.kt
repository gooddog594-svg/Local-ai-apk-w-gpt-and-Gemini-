package com.localai.workspace

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/** Only verified GGUFs can be resumed. Partial bytes are never visible as installed models. */
internal class VerifiedDownloadCache(private val directory: File) {
    companion object {
        val lock = Any()
        private val partialPattern = Regex("[0-9a-f]{64}\\.resume")
        private const val RESERVE = 128L * 1024 * 1024
        internal fun rangeTotal(header: String?, offset: Long, length: Long): Long {
            val match = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(header.orEmpty())
                ?: error("Invalid Content-Range")
            val (start, end, total) = match.destructured
            val first = start.toLong()
            val last = end.toLong()
            val size = total.toLong()
            require(offset > 0 && first == offset && size > offset && last == size - 1 && length == size - offset) {
                "Server returned a different or incomplete range"
            }
            return size
        }
    }

    private fun partials() = directory.listFiles()?.filter { it.isFile && partialPattern.matches(it.name) }.orEmpty()
    fun clear(): Int = synchronized(lock) {
        var removed = 0
        partials().forEach { check(it.delete()) { "Could not clear partial download" }; removed++ }
        removed
    }

    fun part(hash: String): File {
        require(hash.matches(Regex("[0-9a-f]{64}")))
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create model directory" }
        val result = File(directory, "$hash.resume")
        check(result.exists() || partials().size < 4) { "Four unfinished verified downloads stored. Clear them in Models before starting a new one." }
        if (result.exists() && runCatching { result.inputStream().use(ModelHeader::read) }.isFailure) {
            check(result.delete()) { "Cannot remove damaged partial" }
        }
        return result
    }

    fun append(part: File, input: InputStream, offset: Long, total: Long, progress: (Long) -> Unit) {
        require(offset >= 0 && total > offset)
        require(offset == 0L || part.length() == offset)
        check(total - offset <= directory.usableSpace - RESERVE) { "Insufficient storage space" }
        val source = input.buffered()
        if (offset == 0L) {
            source.mark(24)
            ModelHeader.read(source)
            source.reset()
        }
        FileOutputStream(part, offset > 0).use { output ->
            val buffer = ByteArray(256 * 1024)
            var written = offset
            progress(written)
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Download paused")
                val n = source.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                check(n.toLong() <= total - written) { "Download exceeded expected size" }
                check(directory.usableSpace > n + RESERVE) { "Insufficient storage space" }
                output.write(buffer, 0, n)
                written += n
                progress(written)
            }
            check(written == total) { "Incomplete verified download; select Download again to resume" }
            output.fd.sync()
        }
    }

    fun finish(part: File, filename: String, hash: String, total: Long): File {
        check(part.length() == total && total >= 24) { "Incomplete verified model" }
        part.inputStream().use(ModelHeader::read)
        val digest = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Verification paused")
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        if (actual != hash) {
            check(part.delete()) { "Checksum failed; could not remove partial" }
            error("Model checksum mismatch; partial discarded")
        }
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Verification paused")
        val label = filename.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80).trim('.', '_').ifBlank { "model" }
        val destination = File(directory, "$label-${UUID.randomUUID()}.gguf")
        check(part.renameTo(destination)) { "Cannot finalize verified model" }
        return destination
    }
}
