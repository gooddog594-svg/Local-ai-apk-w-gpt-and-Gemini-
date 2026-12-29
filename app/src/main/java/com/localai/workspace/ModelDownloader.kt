package com.localai.workspace

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.io.File

internal fun validateModelDownloadUrl(url: URL) {
    require(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443)) { "Unsafe download URL" }
    val host = url.host.lowercase(java.util.Locale.ROOT)
    require(host == "huggingface.co" || host.endsWith(".huggingface.co") || host.endsWith(".hf.co")) { "Unexpected download host" }
}

internal fun validateModelRepository(repository: String) {
    val parts = repository.split('/')
    require(parts.size == 2 && parts.all {
        it.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,95}")) && !it.contains("..") &&
            !it.contains("--") && !it.endsWith('.') && !it.endsWith('-')
    }) { "Enter a public Hugging Face owner/repository" }
}

internal fun modelDownloadChecksum(repository: String, filename: String, supplied: String?): String? {
    validateModelRepository(repository)
    require(filename.matches(Regex("[A-Za-z0-9._-]{1,200}\\.gguf")) && !filename.contains("..")) {
        "Enter a GGUF filename without a directory"
    }
    val expected = ModelCatalog.entries.firstOrNull { it.repository == repository && it.suggestedFilename == filename }?.sha256
    val manual = supplied?.trim()?.lowercase(java.util.Locale.ROOT)?.takeIf { it.isNotEmpty() }
    require(manual == null || manual.matches(Regex("[0-9a-f]{64}"))) { "Invalid SHA-256" }
    require(expected == null || manual == null || manual == expected) { "Checksum does not match the curated model" }
    return expected ?: manual
}

class ModelDownloader(private val library: ModelLibrary) {
    fun download(repository: String, filename: String, progress: (Long, Long) -> Unit): File =
        download(repository, filename, null, progress)

    fun download(repository: String, filename: String, checksum: String?, progress: (Long, Long) -> Unit): File {
        val expectedSha256 = modelDownloadChecksum(repository, filename, checksum)
        if (expectedSha256 != null) return synchronized(VerifiedDownloadCache.lock) {
            downloadVerified(repository, filename, expectedSha256, progress)
        }
        var url = URL("https://huggingface.co/$repository/resolve/main/$filename")
        repeat(6) {
            validateModelDownloadUrl(url)
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Download cancelled")
            val connection = url.openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty("Accept-Encoding", "identity")
                val code = connection.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    url = URL(url, connection.getHeaderField("Location") ?: error("Missing redirect"))
                } else {
                    check(code == 200) { when (code) {
                        404 -> "Model file not found; check the filename on the publisher page"
                        401, 403 -> "Model download requires access or permission"
                        429 -> "Model server rate limit reached; try again later"
                        else -> "Model download failed (HTTP $code)"
                    } }
                    check(connection.contentEncoding.isNullOrBlank() || connection.contentEncoding.equals("identity", ignoreCase = true)) { "Unexpected compressed model response" }
                    val size = connection.contentLengthLong
                    check(size > 0) { "Model server did not provide a download size" }
                    return connection.inputStream.use { input ->
                        library.importStream(input, filename, size, expectedSha256) { received -> progress(received, size) }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many download redirects")
    }

    private fun downloadVerified(repository: String, filename: String, hash: String, progress: (Long, Long) -> Unit): File {
        val cache = library.verifiedDownloads()
        val part = cache.part(hash)
        val offset = part.length()
        var url = URL("https://huggingface.co/$repository/resolve/main/$filename")
        repeat(6) {
            validateModelDownloadUrl(url)
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Download paused")
            val connection = url.openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
                val code = connection.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    url = URL(url, connection.getHeaderField("Location") ?: error("Missing redirect"))
                } else {
                    check(connection.contentEncoding.isNullOrBlank() || connection.contentEncoding.equals("identity", ignoreCase = true)) { "Unexpected compressed response" }
                    if (code == 416 && offset > 0) {
                        require(connection.getHeaderField("Content-Range") == "bytes */$offset") { "Saved partial no longer matches remote size; clear unfinished downloads to restart" }
                        progress(offset, offset)
                        return cache.finish(part, filename, hash, offset)
                    }
                    val length = connection.contentLengthLong
                    val (start, total) = when (code) {
                        200 -> 0L to length // Server ignored Range: restart from byte zero.
                        206 -> offset to VerifiedDownloadCache.rangeTotal(connection.getHeaderField("Content-Range"), offset, length)
                        else -> error("Model download failed (HTTP $code); saved verified bytes can be retried")
                    }
                    require(total > 0) { "Model server did not provide a download size" }
                    connection.inputStream.use { input -> cache.append(part, input, start, total) { progress(it, total) } }
                    return cache.finish(part, filename, hash, total)
                }
            } finally { connection.disconnect() }
        }
        error("Too many download redirects")
    }
}
