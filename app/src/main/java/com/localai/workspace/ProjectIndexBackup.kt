package com.localai.workspace

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.nio.ByteBuffer

/** A distinct authenticated archive for the saved derived index, not the original project. */
internal object ProjectIndexBackup {
    private val archive = PasswordArchive(80) // LAIP version 1
    private const val MAX_PATH_BYTES = 1000

    fun encode(index: ProjectIndex, password: CharArray): ByteArray {
        require(index.scanned > 0) { "No saved project index" }
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeInt(index.scanned)
            out.writeInt(index.skipped)
            out.writeInt(index.files.size)
            index.files.forEach { file ->
                out.writeText(file.path, MAX_PATH_BYTES)
                out.writeText(file.text, ProjectIndexer.MAX_TEXT_BYTES)
            }
        }
        return archive.encode(buffer.toByteArray(), password)
    }

    fun decode(input: InputStream, password: CharArray): ProjectIndex =
        archive.decode(input, password) { plain ->
            DataInputStream(ByteArrayInputStream(plain)).use { source ->
                val scanned = source.readInt()
                val skipped = source.readInt()
                val count = source.readInt()
                require(scanned in 1..ProjectIndexer.MAX_ENTRIES)
                require(count in 0..ProjectIndexer.MAX_FILES && skipped == scanned - count && skipped >= 0)
                val files = List(count) {
                    IndexedProjectFile(source.readText(MAX_PATH_BYTES), source.readText(ProjectIndexer.MAX_TEXT_BYTES))
                }
                require(source.read() == -1) { "Unexpected trailing index data" }
                ProjectIndex(files, scanned, skipped)
            }
        }

    private fun DataOutputStream.writeText(value: String, limit: Int) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(bytes.size <= limit && bytes.toString(Charsets.UTF_8) == value) { "Invalid or oversized UTF-8" }
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readText(limit: Int): String {
        val size = readInt()
        require(size in 0..limit) { "Invalid index field length" }
        val bytes = ByteArray(size)
        readFully(bytes)
        return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    }
}
