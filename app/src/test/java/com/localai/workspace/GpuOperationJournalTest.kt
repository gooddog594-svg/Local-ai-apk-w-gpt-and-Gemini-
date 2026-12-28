package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class GpuOperationJournalTest {
    private class FakeStore(var marker: Boolean = false) : GpuOperationJournal.Store {
        var enabled = true
        var rejectWrites = false
        var writes = 0
        override fun pending() = marker
        override fun mark(pending: Boolean): Boolean {
            if (rejectWrites) return false
            writes++
            marker = pending
            return true
        }
        override fun disableGpuAndClear(): Boolean {
            if (rejectWrites) return false
            enabled = false
            marker = false
            return true
        }
    }

    @Test fun completedOperationClearsMarker() {
        val store = FakeStore()
        val journal = GpuOperationJournal(store)
        assertEquals("ok", journal.run { assertTrue(store.marker); "ok" })
        assertFalse(store.marker)
        assertTrue(store.enabled)
    }

    @Test fun normalExceptionDoesNotLeaveCrashMarker() {
        val store = FakeStore()
        val journal = GpuOperationJournal(store)
        assertThrows(IllegalArgumentException::class.java) {
            journal.run { throw IllegalArgumentException("native rejection") }
        }
        assertFalse(store.marker)
    }

    @Test fun unfinishedOperationDisablesGpuOnceOnNewProcess() {
        val store = FakeStore(marker = true)
        val journal = GpuOperationJournal(store)
        assertTrue(journal.recoverOnStartup())
        assertFalse(store.marker)
        assertFalse(store.enabled)
        store.enabled = true // explicit retry
        assertFalse(journal.recoverOnStartup())
        assertTrue(store.enabled)
        journal.run { assertTrue(store.marker) }
    }

    @Test fun staleMarkerAndUnwritableStoragePreventGpuCalls() {
        val store = FakeStore(marker = true)
        val journal = GpuOperationJournal(store)
        var called = false
        assertThrows(IllegalStateException::class.java) { journal.run { called = true } }
        assertFalse(called)
        assertTrue(journal.recoverOnStartup())
        store.rejectWrites = true
        assertThrows(IllegalStateException::class.java) { journal.run { called = true } }
        assertFalse(called)
    }

    @Test fun nestedOperationsDoNotClearActiveMarker() {
        val store = FakeStore()
        val journal = GpuOperationJournal(store)
        journal.run {
            assertFalse(journal.recoverOnStartup())
            journal.run { assertTrue(store.marker) }
            assertTrue(store.marker)
        }
        assertFalse(store.marker)
        assertEquals(2, store.writes)
    }
}
