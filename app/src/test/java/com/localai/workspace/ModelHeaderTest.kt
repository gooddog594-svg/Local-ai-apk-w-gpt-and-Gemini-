package com.localai.workspace

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class ModelHeaderTest {
    private fun header(version: Int = 3, tensors: Long = 1): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .put(byteArrayOf(71,71,85,70)).putInt(version)
            .putLong(tensors).putLong(0).array()

    @Test fun readsValidHeader() {
        assertEquals(ModelHeader.Info(3,1,0), ModelHeader.read(header().inputStream()))
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsTruncatedHeader() { ModelHeader.read(header().copyOf(12).inputStream()) }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownVersion() { ModelHeader.read(header(99).inputStream()) }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidMagic() { ModelHeader.read(ByteArray(24).inputStream()) }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyTensorCount() { ModelHeader.read(header(tensors = 0).inputStream()) }
}
