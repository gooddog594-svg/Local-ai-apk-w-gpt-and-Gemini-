package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FileIntegrityTest {
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test fun parsesOnlyCompleteSha256Values() {
        assertEquals(hash, FileIntegrity.expected("  " + hash.uppercase() + "\n"))
        assertEquals(hash, FileIntegrity.expected("sha256:$hash"))
        assertNull(FileIntegrity.expected(hash.dropLast(1)))
        assertNull(FileIntegrity.expected("g".repeat(64)))
        assertNull(FileIntegrity.releaseDigest("sha512:$hash"))
        assertNull(FileIntegrity.releaseDigest(hash))
    }

    @Test fun streamsWithoutTrustingAvailableOrShortReads() {
        val input = object : java.io.ByteArrayInputStream("abc".toByteArray()) {
            override fun available() = 0
            override fun read(bytes: ByteArray, off: Int, len: Int) = super.read(bytes, off, minOf(1, len))
        }
        var copied = 0L
        assertEquals(hash, FileIntegrity.hash(input) { copied = it })
        assertEquals(3L, copied)
    }

    @Test fun cancellationDoesNotReturnPartialDigest() {
        try {
            Thread.currentThread().interrupt()
            assertThrows(InterruptedException::class.java) { FileIntegrity.hash("abc".byteInputStream()) {} }
        } finally { Thread.interrupted() }
    }

    @Test fun handlesLargeAndUnknownSizes() {
        val gib = 1024L * 1024 * 1024
        assertTrue(FileIntegrity.progressLabel(5 * gib, 10 * gib).endsWith("50%"))
        assertFalse(FileIntegrity.progressLabel(5 * gib, null).contains("%"))
    }

    @Test fun releaseAssetsExposeOnlySupportedDigests() {
        val api = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                return """[{"id":1,"tag_name":"v1","assets":[
                    {"name":"model.gguf","size":5368709120,"digest":"sha256:$hash"},
                    {"name":"legacy","size":20,"digest":null}]}]"""
            }
        })
        val assets = api.releases(GitHubTarget("owner/repo", "main")).single().assets
        assertEquals(hash, assets.first().sha256)
        assertEquals(5368709120L, assets.first().bytes)
        assertNull(assets.last().sha256)
    }
}
