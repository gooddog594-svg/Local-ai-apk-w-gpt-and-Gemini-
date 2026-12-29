package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class ScreenshotOcrTest {
    @Test fun usesPowerOfTwoSamplesToBoundDecodedPixels() {
        assertEquals(1, ScreenshotOcr.sampleSize(1080, 1920))
        assertEquals(2, ScreenshotOcr.sampleSize(1440, 3000))
        assertEquals(4, ScreenshotOcr.sampleSize(6000, 4000))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidImageDimensions() { ScreenshotOcr.sampleSize(0, 1080) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedSourceEvenIfDownsamplingWouldFit() { ScreenshotOcr.sampleSize(20000, 20000) }
}
