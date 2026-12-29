package com.localai.workspace

import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** A bounded private index. Original archive/document remains with its provider. */
internal class ProjectIndexStore(directory: File) {
    private val file = AtomicFile(File(directory, "project-index-v1.json"))
    private val maxBytes = 12 * 1024 * 1024

    @Synchronized fun load(): ProjectIndex {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return ProjectIndex(emptyList(), 0, 0)
        val bytes = file.openRead().use { input ->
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
        val root = JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
        require(root.getInt("version") == 1)
        val list = root.getJSONArray("files")
        require(list.length() <= ProjectIndexer.MAX_FILES)
        return ProjectIndex((0 until list.length()).map {
            val entry = list.getJSONObject(it)
            IndexedProjectFile(entry.getString("path"), entry.getString("text"))
        }, root.getInt("scanned"), root.getInt("skipped"))
    }

    @Synchronized fun save(index: ProjectIndex) {
        val entries = JSONArray()
        index.files.forEach { entries.put(JSONObject().put("path", it.path).put("text", it.text)) }
        val bytes = JSONObject().put("version", 1).put("files", entries)
            .put("scanned", index.scanned).put("skipped", index.skipped).toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= maxBytes)
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }
}
