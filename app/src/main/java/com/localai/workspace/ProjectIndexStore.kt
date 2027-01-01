package com.localai.workspace

import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** A bounded private index. Original archive/document remains with its provider. */
internal class ProjectIndexStore(directory: File) {
    private val file = AtomicFile(File(directory, "project-index-v1.json"))
    private val undo = AtomicFile(File(directory, "project-index-undo-v1.json"))
    private val maxBytes = 12 * 1024 * 1024

    private fun exists(target: AtomicFile): Boolean = target.baseFile.exists() || File(target.baseFile.path + ".bak").exists()

    private fun readBytes(target: AtomicFile): ByteArray = target.openRead().use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(out.size() + n <= maxBytes)
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }

    private fun decode(root: JSONObject): ProjectIndex {
        require(root.getInt("version") == 1)
        val list = root.getJSONArray("files")
        require(list.length() <= ProjectIndexer.MAX_FILES)
        return ProjectIndex((0 until list.length()).map {
            val entry = list.getJSONObject(it)
            IndexedProjectFile(entry.getString("path"), entry.getString("text"))
        }, root.getInt("scanned"), root.getInt("skipped"))
    }

    private fun encode(index: ProjectIndex): JSONObject {
        val entries = JSONArray()
        index.files.forEach { entries.put(JSONObject().put("path", it.path).put("text", it.text)) }
        return JSONObject().put("version", 1).put("files", entries)
            .put("scanned", index.scanned).put("skipped", index.skipped)
    }

    private fun parse(bytes: ByteArray): JSONObject =
        JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())

    private fun bytes(value: JSONObject): ByteArray = value.toString().toByteArray(Charsets.UTF_8).also { require(it.size <= maxBytes) }

    private fun write(target: AtomicFile, data: ByteArray) {
        require(data.size <= maxBytes)
        val stream = target.startWrite()
        try { stream.write(data); target.finishWrite(stream) }
        catch (e: Exception) { target.failWrite(stream); throw e }
    }

    private fun digest(data: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(data).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Synchronized fun load(): ProjectIndex =
        if (exists(file)) decode(parse(readBytes(file))) else ProjectIndex(emptyList(), 0, 0)

    @Synchronized fun save(index: ProjectIndex) {
        write(file, bytes(encode(index)))
        // A new import is a separate project, not an editable revision of the old index.
        undo.delete()
    }

    /** Never overwrite a working index from an imported backup. */
    @Synchronized fun restoreBackup(index: ProjectIndex) {
        require(index.scanned > 0 && load() == ProjectIndex(emptyList(), 0, 0)) {
            "Clear the current index explicitly before restoring"
        }
        save(index)
    }

    /** Save the previous revision first. The rollback is valid only for this exact new revision. */
    @Synchronized fun saveEdit(expected: ProjectIndex, next: ProjectIndex) {
        require(expected != next && load() == expected) { "Index changed; reopen before saving" }
        require(expected.files.map { it.path } == next.files.map { it.path } && expected.scanned == next.scanned && expected.skipped == next.skipped)
        val nextBytes = bytes(encode(next))
        val previous = encode(expected)
        val previousDigest = digest(bytes(previous))
        previous.put("undoForSha256", digest(nextBytes)).put("previousSha256", previousDigest)
        write(undo, bytes(previous))
        write(file, nextBytes)
    }

    /** Retain the current revision unless the saved rollback matches it exactly. */
    @Synchronized fun undoLastEdit(): ProjectIndex {
        require(exists(undo) && exists(file)) { "No saved edit rollback" }
        val previous = parse(readBytes(undo))
        require(previous.getString("undoForSha256") == digest(readBytes(file))) { "Index has changed since this rollback was saved" }
        val restored = decode(previous)
        val restoredBytes = bytes(encode(restored))
        require(previous.getString("previousSha256") == digest(restoredBytes)) { "Saved rollback failed its integrity check" }
        write(file, restoredBytes)
        undo.delete()
        return restored
    }
}
