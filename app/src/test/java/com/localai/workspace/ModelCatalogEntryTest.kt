package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class ModelCatalogEntryTest {
    private val revision = "a".repeat(40)
    @Test fun immutableDownloadUrl() {
        val entry = ModelCatalogEntry("owner/model", revision, "model.Q4.gguf", 1024L, "b".repeat(64))
        assertEquals("https://huggingface.co/owner/model/resolve/$revision/model.Q4.gguf", entry.downloadUrl)
        assertTrue(entry.hasIntegrityMetadata)
    }
    @Test fun missingHashIsNotVerifiedMetadata() {
        assertFalse(ModelCatalogEntry("owner/model", revision, "model.gguf", 1024L, null).hasIntegrityMetadata)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsMutableRevision() {
        ModelCatalogEntry("owner/model", "main", "model.gguf", null, null)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsPathTraversal() {
        ModelCatalogEntry("owner/model", revision, "../model.gguf", null, null)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidHash() {
        ModelCatalogEntry("owner/model", revision, "model.gguf", 1024L, "bad")
    }
}
