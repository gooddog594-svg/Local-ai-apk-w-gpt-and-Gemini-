package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.nio.file.Files

class VerifiedDownloadCacheTest {
    private fun fixture() = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        .put(byteArrayOf(71, 71, 85, 70)).putInt(3).putLong(1).putLong(0).array()
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun interruptedDownloadResumesAndPromotesOnlyAfterHashVerification() {
        val directory = Files.createTempDirectory("verified-model-test").toFile()
        try {
            val data = fixture()
            val hash = digest(data)
            val cache = VerifiedDownloadCache(directory)
            val part = cache.part(hash)
            assertTrue(runCatching { cache.append(part, data.copyOfRange(0, 32).inputStream(), 0, 64) {} }.isFailure)
            assertEquals(32L, part.length())
            assertTrue(directory.listFiles()!!.none { it.extension == "gguf" })
            val reopened = VerifiedDownloadCache(directory)
            assertEquals(part, reopened.part(hash))
            reopened.append(part, data.copyOfRange(32, 64).inputStream(), 32, 64) {}
            val result = reopened.finish(part, "fixture.gguf", hash, 64)
            assertArrayEquals(data, result.readBytes())
            assertFalse(part.exists())
        } finally { directory.deleteRecursively() }
    }

    @Test fun wrongHashCannotBecomeInstalledModel() {
        val directory = Files.createTempDirectory("verified-model-test").toFile()
        try {
            val cache = VerifiedDownloadCache(directory)
            val hash = "0".repeat(64)
            val part = cache.part(hash)
            cache.append(part, fixture().inputStream(), 0, 64) {}
            assertTrue(runCatching { cache.finish(part, "fixture.gguf", hash, 64) }.isFailure)
            assertFalse(part.exists())
            assertTrue(directory.listFiles()!!.none { it.extension == "gguf" })
        } finally { directory.deleteRecursively() }
    }

    @Test fun clearOnlyDeletesVerifiedPartials() {
        val directory = Files.createTempDirectory("verified-model-test").toFile()
        try {
            val cache = VerifiedDownloadCache(directory)
            val data = fixture()
            val model = java.io.File(directory, "existing.gguf").apply { writeBytes(data) }
            val part = cache.part(digest(data))
            part.writeBytes(data)
            assertEquals(1, cache.clear())
            assertFalse(part.exists())
            assertArrayEquals(data, model.readBytes())
        } finally { directory.deleteRecursively() }
    }

    @Test fun rangeMustMatchExactOffsetAndLength() {
        assertEquals(64L, VerifiedDownloadCache.rangeTotal("bytes 32-63/64", 32, 32))
        for (range in listOf("bytes 0-63/64","bytes 32-62/64","bytes 32-63/*","bytes 32-63/65", null)) {
            assertTrue(runCatching { VerifiedDownloadCache.rangeTotal(range, 32, 32) }.isFailure)
        }
        assertTrue(runCatching { VerifiedDownloadCache.rangeTotal("bytes 32-63/64", 32, 31) }.isFailure)
    }
}
