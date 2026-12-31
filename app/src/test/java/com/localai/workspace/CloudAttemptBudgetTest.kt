package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class CloudAttemptBudgetTest {
    @Test fun allAttemptsAreCountedAndLimitIsEnforced() {
        val first = CloudAttemptBudget(20, 0, 2).reserve(20)
        assertEquals(1, first.attempts)
        val second = first.reserve(20)
        assertFalse(second.canSend)
        assertTrue(runCatching { second.reserve(20) }.isFailure)
    }

    @Test fun newDayResetsButBackwardClockDoesNot() {
        val used = CloudAttemptBudget(20, 2, 2)
        assertEquals(used, used.onDay(19))
        assertTrue(runCatching { used.reserve(19) }.isFailure)
        assertEquals(CloudAttemptBudget(21, 1, 2), used.reserve(21))
        assertEquals(20L, CloudAttemptBudget.utcDay(20L * 86400000L + 86399999))
        assertEquals(21L, CloudAttemptBudget.utcDay(21L * 86400000L))
    }

    @Test fun unlimitedStillCountsAndChangingLimitDoesNotEraseHistory() {
        val counted = CloudAttemptBudget(20, 10, 0).reserve(20)
        assertEquals(11, counted.attempts)
        assertFalse(counted.copy(limit = 5).canSend)
        assertTrue(counted.copy(limit = 20).canSend)
        assertTrue(runCatching { counted.copy(limit = 1001) }.isFailure)
    }
}
