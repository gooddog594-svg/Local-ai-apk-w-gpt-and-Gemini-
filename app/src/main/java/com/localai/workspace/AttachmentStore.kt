package com.localai.workspace

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID

class AttachmentStore(private val context: Context) {
    private val directory = File(context.filesDir, "attachments")
    fun list(): List<ChatAttachment> = directory.listFiles()
        .orEmpty().filter { it.name.endsWith(".json") }.mapNotNull { metadata ->
            try {
                val json = org.json.JSONObject(metadata.readText())
                val id = metadata.name.removeSuffix(".json")
                val file = File(directory, id)
                if (!file.isFile) null else ChatAttachment(json.getString("name"), json.getString("mime"), file.absolutePath)
            } catch (_: Exception) { null }
        }

    fun remove(attachment: ChatAttachment) {
        val file = File(attachment.privateFilePath).canonicalFile
        require(file.parentFile == directory.canonicalFile) { "Invalid attachment location" }
        require(runCatching { UUID.fromString(file.name).toString() == file.name }.getOrDefault(false)) {
            "Invalid attachment identifier"
        }
        val metadata = File(directory, "${file.name}.json")
        check(!file.exists() || file.delete()) { "Cannot delete attachment" }
        check(!metadata.exists() || metadata.delete()) { "Cannot delete attachment metadata" }
    }

    fun import(uri: Uri): ChatAttachment {
        require(uri.scheme == "content") { "Choose a file using the Android file picker" }
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create attachment directory" }
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Attachment"
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val id = UUID.randomUUID().toString()
        val partial = File(directory, "$id.partial")
        val destination = File(directory, id)
        try {
            val input = resolver.openInputStream(uri) ?: error("Cannot open attachment")
            input.use { source ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 25L * 1024 * 1024) { "Attachment exceeds 25 MiB limit" }
                        check(directory.usableSpace > count + 64L * 1024 * 1024) { "Insufficient storage" }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            check(partial.renameTo(destination)) { "Cannot save attachment" }
            val metadata = File(directory, "$id.json")
            val temporaryMetadata = File(directory, "$id.json.partial")
            try {
                temporaryMetadata.outputStream().use {
                    it.write(org.json.JSONObject().put("name", name).put("mime", mime).toString().toByteArray(Charsets.UTF_8))
                    it.fd.sync()
                }
                check(temporaryMetadata.renameTo(metadata)) { "Cannot save attachment metadata" }
            } catch (e: Exception) {
                destination.delete()
                throw e
            } finally { temporaryMetadata.delete() }
            return ChatAttachment(name, mime, destination.absolutePath)
        } finally {
            partial.delete()
        }
    }
}
