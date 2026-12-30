package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class OfflineRecoveryTest {
    @Test fun minimalRetryPreservesChatAndRejectsAnsweredTurns() {
        val history = List(300) { "message $it" to "Local" }
        assertEquals(history.takeLast(256), localChatWindow(history, false, false))
        assertEquals(listOf(history.last()), localChatWindow(history, true, true))
        assertEquals(300, history.size)
        assertThrows(IllegalArgumentException::class.java) { localChatWindow(history, false, true) }
        assertThrows(IllegalArgumentException::class.java) {
            localChatWindow(history + ("reply" to "AI:Local"), true, true)
        }
    }

    @Test fun pausedRoutesAgreeWithInference() {
        assertNull(LocalResourcePolicy.pauseReason(false, 3))
        for ((low, heat) in listOf(false to 4, true to 0)) {
            val reason = LocalResourcePolicy.pauseReason(low, heat)
            assertNotNull(reason)
            assertEquals(reason, assertThrows(IllegalStateException::class.java) {
                LocalResourcePolicy.checkReady(low, heat)
            }.message)
        }
    }

    @Test fun backupRejectsCoercedVersionsAndBodies() {
        for (raw in listOf("""{"version":"1","messages":[]}""",
            """{"version":1,"messages":[{"source":"Local","body":null}]}""",
            """{"version":1,"messages":[{"source":"Local","body":23}]}""")) {
            assertThrows(IllegalArgumentException::class.java) { ChatBackup.decode(raw.byteInputStream()) }
        }
    }
}
