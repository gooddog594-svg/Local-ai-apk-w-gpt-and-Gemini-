package com.localai.workspace

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ProjectIndexTest {
    private fun zip(vararg files: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            files.forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }

    @Test fun indexesTextAndFindsExactSourceLine() {
        val index = ProjectIndexer.zip(zip("src/Main.kt" to "class Demo\nfun calculate() = 42\n", "photo.jpg" to "ignored"))
        assertEquals(2, index.scanned)
        assertEquals(1, index.skipped)
        val hit = index.search("CALCULATE").single()
        assertEquals("src/Main.kt", hit.path)
        assertEquals(2, hit.line)
        assertTrue(hit.excerpt.contains("calculate"))
        assertTrue(index.report().contains("src/Main.kt"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTraversal() {
        ProjectIndexer.zip(zip("../escape.txt" to "not extracted"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBackslashTraversal() {
        ProjectIndexer.zip(zip("..\\escape.txt" to "not extracted"))
    }

    @Test fun skipsOversizedAndKnownSecretFiles() {
        val index = ProjectIndexer.zip(zip("big.txt" to "a".repeat(ProjectIndexer.MAX_TEXT_BYTES + 1),
            ".env" to "PRIVATE=value", "readme.md" to "valid"))
        assertEquals(listOf("readme.md"), index.files.map { it.path })
        assertEquals(2, index.skipped)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsExcessExpandedBytesEvenWhenSkipped() {
        ProjectIndexer.zip(zip("large.bin" to "x".repeat(16 * 1024 * 1024 + 1)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidUtf8Text() {
        ProjectIndexer.text(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28)))
    }

    @Test fun ranksMultipleRelevantTermsAndReportsEvidence() {
        val index = ProjectIndexer.zip(zip("src/cache.kt" to "cache entries and retry logic",
            "notes.md" to "cache notes", "misc.txt" to "other"))
        val hits = index.searchRelevant("How cache retry works")
        assertEquals(listOf("src/cache.kt", "notes.md"), hits.map { it.path })
        assertEquals(listOf("cache", "retry"), hits.first().matchedTerms)
        assertTrue(hits.first().excerpt.contains("retry"))
        assertTrue(index.searchRelevant("the and").isEmpty())
    }

    @Test fun savesEditedTextAndExportsOnlyIndexedFiles() {
        val original = ProjectIndexer.zip(zip("src/main.kt" to "old source", "photo.jpg" to "ignored"))
        val edited = original.replaceText("src/main.kt", "new source")
        assertEquals("old source", original.files.single().text)
        assertEquals("new source", edited.files.single().text)
        val out = ByteArrayOutputStream()
        edited.exportTextArchive(out)
        val restored = ProjectIndexer.zip(ByteArrayInputStream(out.toByteArray()))
        assertEquals(listOf("src/main.kt"), restored.files.map { it.path })
        assertEquals("new source", restored.files.single().text)
    }

    @Test(expected = IllegalArgumentException::class)
    fun cannotEditUnindexedPath() {
        ProjectIndexer.zip(zip("source.txt" to "old")).replaceText("other.txt", "new")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedUtf8Edit() {
        ProjectIndexer.zip(zip("source.txt" to "old")).replaceText("source.txt", "é".repeat(20000))
    }
}
