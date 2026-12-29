package com.localai.workspace
import org.junit.Assert.*
import org.junit.Test
class ApkVerificationTest {
    @Test fun requiresExactlyOneDigest() {
        val digest = "a".repeat(64)
        assertEquals(digest, ApkVerification.normalizeHash("  " + digest.uppercase() + "\n"))
        listOf("", digest.dropLast(1), digest + " file.apk", "g".repeat(64), digest + "\n" + digest)
            .forEach { assertTrue(runCatching { ApkVerification.normalizeHash(it) }.isFailure) }
    }
}
