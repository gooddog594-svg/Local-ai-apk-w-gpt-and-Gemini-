package com.localai.workspace

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class ChatBackupTest {
    private val user = "hello" to "Local"
    private val reply = "answer" to "AI:Local"

    @Test fun roundTripPreservesUnicodeAndProviderLabels() {
        val messages = listOf(user, reply, "こんにちは" to "Gemini")
        assertEquals(messages, ChatBackup.decode(ByteArrayInputStream(ChatBackup.encode(messages))))
    }

    @Test fun repeatedRestoreOnlyAppendsMissingSuffix() {
        val backup = listOf(user, reply)
        assertEquals(listOf(reply), ChatBackup.missingSuffix(listOf(user), backup))
        assertTrue(ChatBackup.missingSuffix(backup, backup).isEmpty())
        assertTrue(ChatBackup.missingSuffix(backup, listOf(user)).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesDifferentHistory() {
        ChatBackup.missingSuffix(listOf("different" to "Local"), listOf(user, reply))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownProvider() {
        ChatBackup.encode(listOf("message" to "unknown"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedBackupBeforeParsing() {
        ChatBackup.decode(ByteArrayInputStream(ByteArray(ChatBackup.MAX_BYTES + 1)))
    }
}
