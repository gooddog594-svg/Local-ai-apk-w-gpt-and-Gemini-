package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class InferenceStatsTest {
    @Test fun nativeCountersConvertToRatesAndContextFraction() {
        val stats = InferenceStats(100, 20, 200, 500_000, 2_000_000, 750_000)
        assertEquals(200.0, stats.prefillRate!!, 0.001)
        assertEquals(10.0, stats.generationRate!!, 0.001)
        assertEquals(0.75, stats.firstTokenSeconds!!, 0.001)
        assertEquals(120L, stats.usedTokens)
        assertEquals(0.6f, stats.contextFraction, 0.001f)
    }

    @Test fun nativeOmissionCounterDoesNotChangeTokenUsage() {
        val stats = InferenceStats(100, 20, 200, 500_000, 2_000_000, 750_000, nativeOmittedMessages = 2)
        assertEquals(2L, stats.nativeOmittedMessages)
        assertEquals(120L, stats.usedTokens)
        assertEquals(0L, stats.copy(nativeOmittedMessages = 0).nativeOmittedMessages)
    }

    @Test fun missingMeasurementsDoNotInventThroughput() {
        val stats = InferenceStats(10, 0, 0, 0, 0, -1)
        assertNull(stats.prefillRate)
        assertNull(stats.generationRate)
        assertNull(stats.firstTokenSeconds)
        assertEquals(0f, stats.contextFraction, 0f)
    }
}
