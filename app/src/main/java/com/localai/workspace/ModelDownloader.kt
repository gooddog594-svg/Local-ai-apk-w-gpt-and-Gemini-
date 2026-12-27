package com.localai.workspace

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.io.File

class ModelDownloader(private val library: ModelLibrary) {
    fun download(repository: String, filename: String, progress: (Long, Long) -> Unit): File {
        require(repository in ModelCatalog.entries.map { it.repository })
        require(filename.matches(Regex("[A-Za-z0-9._-]+\\.gguf")))
        var url = URL("https://huggingface.co/$repository/resolve/main/$filename")
        repeat(6) {
            require(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443))
            val host = url.host.lowercase()
            require(host == "huggingface.co" || host.endsWith(".huggingface.co") || host.endsWith(".hf.co")) { "Unexpected download host" }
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
                    check(code == 200) { "Model download failed (HTTP $code)" }
                    val size = connection.contentLengthLong
                    check(size > 0) { "Model server did not provide a download size" }
                    return connection.inputStream.use { input ->
                        library.importStream(input, filename, size) { received -> progress(received, size) }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many download redirects")
    }
}
