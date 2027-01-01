package com.localai.workspace

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.*
import org.junit.Test

class ProjectIndexBackupTest {
    private val secret = "project test passphrase".toCharArray()
    private val index = ProjectIndex(listOf(IndexedProjectFile("src/é.kt", "edited ☃\n\ttext")), 3, 2)

    @Test fun roundTripPreservesEditsAndCounts() {
        val first = ProjectIndexBackup.encode(index, secret)
        val second = ProjectIndexBackup.encode(index, secret)
        assertFalse(first.contentEquals(second))
        assertEquals(index, ProjectIndexBackup.decode(first.inputStream(), secret))
        assertEquals(index, ProjectIndexBackup.decode(second.inputStream(), secret))
        val maximum = ProjectIndex(List(48) { IndexedProjectFile("file-$it.txt", "é".repeat(16384)) }, 256, 208)
        assertEquals(maximum, ProjectIndexBackup.decode(ProjectIndexBackup.encode(maximum, secret).inputStream(), secret))
    }

    @Test fun rejectsWrongPasswordTamperTruncationAndOtherFormats() {
        val encrypted = ProjectIndexBackup.encode(index, secret)
        assertTrue(runCatching { ProjectIndexBackup.decode(encrypted.inputStream(), "wrong password".toCharArray()) }.isFailure)
        val changed = encrypted.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertTrue(runCatching { ProjectIndexBackup.decode(changed.inputStream(), secret) }.isFailure)
        assertTrue(runCatching { ProjectIndexBackup.decode(encrypted.copyOf(20).inputStream(), secret) }.isFailure)
        val chat = EncryptedChatBackup.encode(listOf("Question" to "Local"), secret)
        assertTrue(runCatching { ProjectIndexBackup.decode(chat.inputStream(), secret) }.isFailure)
        assertTrue(runCatching { ProjectIndexBackup.encode(ProjectIndex(emptyList(), 0, 0), secret) }.isFailure)
    }

    private fun malformed(block: DataOutputStream.() -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { it.block() }
        return PasswordArchive(80).encode(bytes.toByteArray(), secret)
    }

    @Test fun authenticatedMalformedPayloadStillRejected() {
        val wrongCount = malformed { writeInt(1); writeInt(0); writeInt(49) }
        val oversizedField = malformed { writeInt(1); writeInt(0); writeInt(1); writeInt(Int.MAX_VALUE) }
        val trailing = malformed { writeInt(1); writeInt(1); writeInt(0); writeByte(7) }
        val unsafePath = malformed {
            writeInt(1); writeInt(0); writeInt(1)
            val path = "../escape.txt".toByteArray(); writeInt(path.size); write(path); writeInt(0)
        }
        val badUtf8 = malformed { writeInt(1); writeInt(0); writeInt(1); writeInt(1); writeByte(0xff); writeInt(0) }
        listOf(wrongCount, oversizedField, trailing, unsafePath, badUtf8).forEach {
            assertTrue(runCatching { ProjectIndexBackup.decode(it.inputStream(), secret) }.isFailure)
        }
    }
}
