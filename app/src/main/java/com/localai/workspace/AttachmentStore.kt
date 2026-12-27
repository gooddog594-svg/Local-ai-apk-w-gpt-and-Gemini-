package com.localai.workspace

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID

class AttachmentStore(private val context: Context) {
    private val directory = File(context.filesDir, "attachments")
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
            return ChatAttachment(name, mime, destination.absolutePath)
        } finally {
            partial.delete()
        }
    }
}
