package com.localai.workspace

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/** Source-only import. Never executes files or commits a remote repository. */
internal object AiSourceProject {
    private const val MAX_TOTAL = 128 * 1024
    private const val MAX_RAW = 512 * 1024
    private val extensions = setOf("html", "css", "js", "ts", "json", "md", "txt", "kt", "java", "xml", "gradle", "kts", "py", "csv")
    private fun validate(files: List<StarterFile>): List<StarterFile> {
        require(files.size in 1..16)
        var total = 0L
        val seen = mutableSetOf<String>()
        files.forEach { file ->
            val path = file.path
            require(path.length in 1..180 && path.split('/').all {
                it.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")) && !it.endsWith('.') &&
                    !it.substringBefore('.').uppercase(java.util.Locale.ROOT).matches(Regex("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]"))
            })
            require(path.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in extensions)
            require(seen.add(path.lowercase(java.util.Locale.ROOT))) { "Duplicate or case-colliding path" }
            require('\u0000' !in file.content)
            val bytes = file.content.toByteArray(Charsets.UTF_8).size
            require(bytes <= 32 * 1024)
            total += bytes
            require(total <= MAX_TOTAL)
        }
        require(seen.none { path -> seen.any { other -> other != path && other.startsWith("$path/") } }) { "File/directory collision" }
        return files
    }

    fun parse(reply: String): List<StarterFile> {
        require(reply.toByteArray(Charsets.UTF_8).size <= MAX_RAW)
        val trimmed = reply.trim()
        val json = if (trimmed.startsWith("```json\n") && trimmed.endsWith("\n```"))
            trimmed.removePrefix("```json\n").removeSuffix("\n```") else trimmed
        val tokener = org.json.JSONTokener(json)
        val root = tokener.nextValue() as? JSONObject ?: error("Expected project JSON object")
        require(tokener.nextClean() == '\u0000')
        require(root.keys().asSequence().toSet() == setOf("version", "files") && root.getInt("version") == 1)
        val entries = root.getJSONArray("files")
        require(entries.length() in 1..16)
        return validate((0 until entries.length()).map { i ->
            val item = entries.getJSONObject(i)
            require(item.keys().asSequence().toSet() == setOf("path", "content"))
            StarterFile(item.get("path") as? String ?: error("Invalid path"), item.get("content") as? String ?: error("Invalid content"))
        })
    }

    fun writeZip(files: List<StarterFile>, output: OutputStream) {
        validate(files)
        ZipOutputStream(output).use { zip ->
            files.forEach { file ->
                zip.putNextEntry(ZipEntry(file.path))
                zip.write(file.content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }
}
