package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class CustomModelDownloadTest {
    @Test fun acceptsPublicRepositoryAndOptionalHash() {
        val hash = "a".repeat(64)
        assertEquals(hash, modelDownloadChecksum("publisher/model-GGUF", "model-q4.gguf", hash.uppercase()))
        assertNull(modelDownloadChecksum("publisher/model-GGUF", "model-q4.gguf", null))
    }

    @Test fun preservesKnownFixtureChecksum() {
        val entry = ModelCatalog.entries.first()
        assertEquals(entry.sha256, modelDownloadChecksum(entry.repository, entry.suggestedFilename, null))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsConflictingCuratedChecksum() {
        val entry = ModelCatalog.entries.first()
        modelDownloadChecksum(entry.repository, entry.suggestedFilename, "0".repeat(64))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRepositoryPathTraversal() { validateModelRepository("owner/../other") }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsFilenamePathTraversal() { modelDownloadChecksum("owner/model", "../other.gguf", null) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsafeChecksum() { modelDownloadChecksum("owner/model", "model.gguf", "123") }
}
