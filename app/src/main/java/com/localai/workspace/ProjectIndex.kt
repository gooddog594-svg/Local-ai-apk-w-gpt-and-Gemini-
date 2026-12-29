package com.localai.workspace

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream

internal data class IndexedProjectFile(val path: String, val text: String)
internal data class ProjectSearchHit(val path: String, val line: Int, val excerpt: String, val matchedTerms: List<String> = emptyList())
internal data class ProjectIndex(val files: List<IndexedProjectFile>, val scanned: Int, val skipped: Int) {
    init {
        require(scanned in 0..ProjectIndexer.MAX_ENTRIES)
        require(files.size <= ProjectIndexer.MAX_FILES && skipped >= 0 && skipped == scanned - files.size)
        require(files.map { it.path }.distinct().size == files.size)
        files.forEach {
            ProjectIndexer.validatePath(it.path)
            require(it.text.toByteArray(Charsets.UTF_8).size <= ProjectIndexer.MAX_TEXT_BYTES)
            require('\u0000' !in it.text)
        }
    }

    /** Literal, case-insensitive retrieval. No embedding or semantic claims. */
    fun search(query: String): List<ProjectSearchHit> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        require(needle.length <= 120)
        return files.asSequence().mapNotNull { file ->
            val match = file.text.indexOf(needle, ignoreCase = true)
            if (match < 0) null else {
                val line = 1 + file.text.take(match).count { it == '\n' }
                val from = (match - 100).coerceAtLeast(0)
                val to = (match + needle.length + 160).coerceAtMost(file.text.length)
                ProjectSearchHit(file.path, line, file.text.substring(from, to))
            }
        }.take(20).toList()
    }

    /** Bounded term matching, not embeddings. Rank by matched terms and path relevance. */
    fun searchRelevant(query: String): List<ProjectSearchHit> {
        require(query.length <= 120)
        val ignore = setOf("the", "and", "for", "to", "with", "what", "how", "where", "this", "that", "is", "in", "of")
        val terms = Regex("[a-zA-Z0-9_]{2,}").findAll(query.lowercase(java.util.Locale.ROOT))
            .map { it.value }.filter { it !in ignore }.distinct().take(12).toList()
        if (terms.isEmpty()) return emptyList()
        return files.mapNotNull { file ->
            val matches = terms.mapNotNull { term ->
                val at = file.text.indexOf(term, ignoreCase = true)
                if (at < 0) null else term to at
            }
            if (matches.isEmpty()) return@mapNotNull null
            val match = matches.minOf { it.second }
            val pathMatches = matches.count { (term, _) -> file.path.contains(term, ignoreCase = true) }
            val score = 3 * matches.size + pathMatches
            val line = 1 + file.text.take(match).count { it == '\n' }
            val from = (match - 100).coerceAtLeast(0)
            val to = (match + 240).coerceAtMost(file.text.length)
            score to ProjectSearchHit(file.path, line, file.text.substring(from, to), matches.map { it.first })
        }.sortedWith(compareByDescending<Pair<Int, ProjectSearchHit>> { it.first }.thenBy { it.second.path })
            .take(20).map { it.second }
    }

    fun replaceText(path: String, replacement: String): ProjectIndex {
        require(files.any { it.path == path }) { "File is not indexed" }
        require(replacement.toByteArray(Charsets.UTF_8).size <= ProjectIndexer.MAX_TEXT_BYTES && '\u0000' !in replacement)
        return copy(files = files.map { if (it.path == path) it.copy(text = replacement) else it })
    }

    /** Exports only the explicitly indexed text files, not skipped archive content. */
    fun exportTextArchive(output: java.io.OutputStream) {
        require(files.isNotEmpty())
        java.util.zip.ZipOutputStream(output).use { zip ->
            files.forEach { item ->
                ProjectIndexer.validatePath(item.path)
                zip.putNextEntry(java.util.zip.ZipEntry(item.path))
                zip.write(item.text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }

    fun report(): String = buildString {
        appendLine("Local project index")
        appendLine("Entries inspected: $scanned")
        appendLine("Text files indexed: ${files.size}")
        appendLine("Entries skipped: $skipped")
        appendLine("Only bounded UTF-8 source/text was indexed. No extraction, execution, or network access.")
        files.forEach { appendLine("${it.path} · ${it.text.toByteArray(Charsets.UTF_8).size} bytes") }
    }
}

/** Never extracts archives onto disk or executes their contents. */
internal object ProjectIndexer {
    const val MAX_ENTRIES = 256
    const val MAX_FILES = 48
    const val MAX_TEXT_BYTES = 32 * 1024
    private const val MAX_ARCHIVE_BYTES = 16 * 1024 * 1024
    private val extensions = setOf("kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "css", "json",
        "xml", "yaml", "yml", "toml", "md", "txt", "csv", "log", "c", "h", "cpp", "hpp", "rs", "go", "cs", "gradle", "sql", "sh")
    private val names = setOf("readme", "license", "dockerfile", "makefile", "cmakelists.txt", ".gitignore")

    fun validatePath(path: String) {
        require(path.length in 1..250 && !path.startsWith('/') && '\\' !in path && ':' !in path)
        require(path.none { it.isISOControl() })
        require(path.split('/').none { it.isEmpty() || it == "." || it == ".." })
    }

    private fun eligible(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase(java.util.Locale.ROOT)
        if (path.split('/').any { it.equals(".git", true) || it.equals("node_modules", true) }) return false
        if (name.startsWith(".env") || name.contains("credential") || name.contains("secret") || name.contains("keystore")) return false
        return name in names || name.substringAfterLast('.', "") in extensions
    }

    private fun decode(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().takeIf { '\u0000' !in it }
    } catch (_: java.nio.charset.CharacterCodingException) { null }

    fun text(input: InputStream): ProjectIndex {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            check(!Thread.currentThread().isInterrupted) { "Indexing cancelled" }
            val n = input.read(buffer)
            if (n < 0) break
            require(bytes.size() + n <= MAX_TEXT_BYTES) { "Text file exceeds 32 KiB" }
            bytes.write(buffer, 0, n)
        }
        val text = requireNotNull(decode(bytes.toByteArray())) { "Only UTF-8 text is supported" }
        return ProjectIndex(listOf(IndexedProjectFile("document.txt", text)), 1, 0)
    }

    fun zip(input: InputStream): ProjectIndex {
        val files = mutableListOf<IndexedProjectFile>()
        val seen = mutableSetOf<String>()
        var scanned = 0
        var total = 0L
        ZipInputStream(LimitedInput(input)).use { zip ->
            val buffer = ByteArray(4096)
            while (true) {
                check(!Thread.currentThread().isInterrupted) { "Indexing cancelled" }
                val entry = zip.nextEntry ?: break
                require(++scanned <= MAX_ENTRIES) { "Archive has too many entries" }
                val path = if (entry.isDirectory) entry.name.removeSuffix("/") else entry.name
                validatePath(path)
                require(seen.add(path)) { "Archive contains duplicate paths" }
                val collect = !entry.isDirectory && files.size < MAX_FILES && eligible(path)
                val out = ByteArrayOutputStream()
                var size = 0L
                while (true) {
                    check(!Thread.currentThread().isInterrupted) { "Indexing cancelled" }
                    val n = zip.read(buffer)
                    if (n < 0) break
                    size += n
                    total += n
                    require(total <= MAX_ARCHIVE_BYTES) { "Archive exceeds expanded size limit" }
                    if (collect && size <= MAX_TEXT_BYTES) out.write(buffer, 0, n)
                }
                if (collect && size <= MAX_TEXT_BYTES) {
                    decode(out.toByteArray())?.let { files.add(IndexedProjectFile(path, it)) }
                }
                zip.closeEntry()
            }
        }
        require(scanned > 0) { "No readable ZIP entries" }
        return ProjectIndex(files, scanned, scanned - files.size)
    }

    private class LimitedInput(input: InputStream) : FilterInputStream(input) {
        private var count = 0L
        private fun account(n: Int) {
            if (n > 0) {
                count += n
                require(count <= MAX_ARCHIVE_BYTES) { "Compressed archive exceeds size limit" }
            }
        }
        override fun read(): Int = super.read().also { if (it >= 0) account(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { account(it) }
    }
}
