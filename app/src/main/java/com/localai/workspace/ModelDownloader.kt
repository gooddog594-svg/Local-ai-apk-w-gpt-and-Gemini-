package com.localai.workspace

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.io.File

internal fun validateModelDownloadUrl(url: URL) {
    require(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443)) { "Unsafe download URL" }
    val host = url.host.lowercase(java.util.Locale.ROOT)
    require(host == "huggingface.co" || host.endsWith(".huggingface.co") || host.endsWith(".hf.co")) { "Unexpected download host" }
}

class ModelDownloader(private val library: ModelLibrary) {
    fun download(repository: String, filename: String, progress: (Long, Long) -> Unit): File {
        val entry = ModelCatalog.entries.firstOrNull { it.repository == repository }
            ?: throw IllegalArgumentException("Unknown model repository")
        val expectedSha256 = entry.sha256.takeIf { filename == entry.suggestedFilename }
        require(filename.matches(Regex("[A-Za-z0-9._-]+\\.gguf")))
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
}
