package com.localai.workspace

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class EncryptedChatBackupTest {
    private val messages = listOf("Private test" to "Local", "Response" to "AI:Local")
    private val secret = "test passphrase".toCharArray()

    @Test fun roundTripUsesRandomSaltAndNonce() {
        val a = EncryptedChatBackup.encode(messages, secret)
        val b = EncryptedChatBackup.encode(messages, secret)
        assertFalse(a.contentEquals(b))
        assertFalse(String(a, Charsets.ISO_8859_1).contains("Private test"))
        assertEquals(messages, EncryptedChatBackup.decode(ByteArrayInputStream(a), secret))
        assertEquals(messages, EncryptedChatBackup.decode(ByteArrayInputStream(b), secret))
    }

    @Test fun wrongPasswordOrTamperingFailsClosed() {
        val encrypted = EncryptedChatBackup.encode(messages, secret)
        assertTrue(runCatching { EncryptedChatBackup.decode(ByteArrayInputStream(encrypted), "wrong secret".toCharArray()) }.isFailure)
        val changed = encrypted.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertTrue(runCatching { EncryptedChatBackup.decode(ByteArrayInputStream(changed), secret) }.isFailure)
        assertTrue(runCatching { EncryptedChatBackup.decode(ByteArrayInputStream(encrypted.copyOf(10)), secret) }.isFailure)
        assertTrue(runCatching { EncryptedChatBackup.encode(messages, "short".toCharArray()) }.isFailure)
    }
}
