package com.localai.workspace

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ModelLibrary(private val context: Context) {
    private val directory = File(context.filesDir, "models")
    internal fun verifiedDownloads() = VerifiedDownloadCache(directory)
    fun list(): List<File> = directory.listFiles()
        ?.filter { it.isFile && it.extension == "gguf" }
        ?.sortedBy { it.name } ?: emptyList()

    private fun checkedModel(model: File): File {
        val file = model.canonicalFile
        require(file.parentFile == directory.canonicalFile && file.extension == "gguf" && file.isFile) {
            "Invalid model location"
        }
        return file
    }

    @Synchronized fun inspect(model: File): ModelHeader.Info =
        checkedModel(model).inputStream().use(ModelHeader::read)

    @Synchronized internal fun inspectMetadata(model: File): GgufInspection =
        checkedModel(model).inputStream().use { GgufInspection.read(it) }

    /** Explicit destination via Android picker; stream the GGUF without loading another copy into RAM. */
    @Synchronized fun exportModel(model: File, destination: Uri, progress: (Long, Long) -> Unit = { _, _ -> }) {
        require(destination.scheme == "content")
        val source = checkedModel(model)
        val total = source.length()
        require(total > 0)
        val output = context.contentResolver.openOutputStream(destination, "wt") ?: error("Cannot open export destination")
        output.use { out ->
            source.inputStream().use { input ->
                val buffer = ByteArray(256 * 1024)
                var copied = 0L
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException("Model export cancelled")
                    val count = input.read(buffer)
                    if (count < 0) break
                    copied += count
                    require(copied <= total) { "Model changed during export" }
                    out.write(buffer, 0, count)
                    progress(copied, total)
                }
                check(copied == total) { "Incomplete model export" }
                out.flush()
            }
        }
    }

    @Synchronized fun remove(model: File) {
        val file = model.canonicalFile
        require(file.parentFile == directory.canonicalFile && file.extension == "gguf") { "Invalid model location" }
        check(!file.exists() || file.delete()) { "Cannot delete model" }
    }

    @Synchronized fun recoverInterruptedImports(): Int {
        return directory.listFiles()?.count { file ->
            file.isFile && file.extension == "partial" &&
                runCatching { UUID.fromString(file.nameWithoutExtension) }.isSuccess &&
                file.delete()
        } ?: 0
    }

    // Call from an IO dispatcher. Never load the entire model into RAM.
    @Synchronized fun importModel(uri: Uri, expectedSha256: String? = null, progress: (Long, Long?) -> Unit = { _, _ -> }): File {
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create model directory" }
        val metadata = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME,
                android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val nameColumn = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                val name = if (nameColumn >= 0 && !cursor.isNull(nameColumn)) cursor.getString(nameColumn) else ""
                val size = if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) cursor.getLong(sizeColumn).takeIf { it > 0 } else null
                name to size
            }
        }.getOrNull()
        val source = context.contentResolver.openInputStream(uri) ?: error("Cannot open selected model")
        return source.use { input ->
            importStream(input, metadata?.first.orEmpty(), metadata?.second, expectedSha256) { written ->
                progress(written, metadata?.second)
            }
        }
    }

    @Synchronized fun importStream(source: java.io.InputStream, original: String, expectedBytes: Long? = null, expectedSha256: String? = null, progress: (Long) -> Unit = {}): File {
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create model directory" }
        require(expectedBytes == null || expectedBytes > 0) { "Invalid model size" }
        if (expectedBytes != null) check(expectedBytes <= directory.usableSpace - 128L * 1024 * 1024) { "Insufficient storage space" }
        val digest = expectedSha256?.let {
            require(it.matches(Regex("[0-9a-f]{64}"))) { "Invalid expected SHA-256" }
            java.security.MessageDigest.getInstance("SHA-256")
        }
        val id = UUID.randomUUID().toString()
        val partial = File(directory, "$id.partial")
        val label = original.orEmpty().substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80).trim('.', '_').ifBlank { "model" }
        val destination = File(directory, "$label-$id.gguf")
        try {
            source.buffered().use { input ->
                input.mark(24)
                ModelHeader.read(input)
                input.reset()
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var written = 0L
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedException("Model import cancelled")
                        val count = input.read(buffer)
                        if (count < 0) break
                        check(directory.usableSpace > count + 128L * 1024 * 1024) {
                            "Insufficient storage space"
                        }
                        written += count
                        check(expectedBytes == null || written <= expectedBytes) { "Download exceeds expected size" }
                        output.write(buffer, 0, count)
                        digest?.update(buffer, 0, count)
                        progress(written)
                    }
                    check(expectedBytes == null || written == expectedBytes) { "Incomplete model download" }
                    output.fd.sync()
                }
            }
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Model import cancelled")
            if (digest != null) {
                val actual = FileIntegrity.finish(digest)
                check(actual == expectedSha256) { "Model checksum mismatch. File was not saved." }
            }
            check(partial.renameTo(destination)) { "Cannot finalize model import" }
            return destination
        } finally {
            partial.delete()
        }
    }
}
