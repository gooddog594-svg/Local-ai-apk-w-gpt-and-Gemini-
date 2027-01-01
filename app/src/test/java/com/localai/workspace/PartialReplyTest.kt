package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class PartialReplyTest {
    @Test fun incompleteUtf8TailIsNotReplaced() {
        val complete = "Hello 🌍".toByteArray(Charsets.UTF_8)
        assertEquals(PartialReply("Hello ", 8), PartialReply.decode(complete.copyOf(complete.size - 1), 8))
        assertEquals(PartialReply("Hello 🌍", 32), PartialReply.decode(complete, 32))
    }

    @Test fun rejectsOversizedAndInvalidTokenSnapshots() {
        assertNull(PartialReply.decode("  ".toByteArray(), 8))
        assertThrows(IllegalArgumentException::class.java) { PartialReply.decode(ByteArray(262145), 8) }
        assertThrows(IllegalArgumentException::class.java) { PartialReply.decode("text".toByteArray(), 0) }
        assertThrows(IllegalArgumentException::class.java) { PartialReply("text", 2049) }
    }
}
