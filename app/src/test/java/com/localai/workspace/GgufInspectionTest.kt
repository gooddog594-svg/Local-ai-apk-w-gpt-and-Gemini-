package com.localai.workspace

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class GgufInspectionTest {
    private val buffer = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
    private fun header(entries: Long) {
        buffer.put("GGUF".toByteArray()).putInt(3).putLong(100).putLong(entries)
    }
    private fun string(value: String) {
        val bytes = value.toByteArray()
        buffer.putLong(bytes.size.toLong()).put(bytes)
    }
    private fun scan() = GgufInspection.read(buffer.array().copyOf(buffer.position()).inputStream())

    @Test fun skipsArraysAndRespectsArchitectureTrainingLimit() {
        header(5)
        string("tokenizer.ggml.tokens")
        buffer.putInt(9).putInt(8).putLong(2)
        string("hello"); string("世界")
        string("tokenizer.ggml.scores")
        buffer.putInt(9).putInt(6).putLong(2).putLong(0)
        string("llama.context_length"); buffer.putInt(4).putInt(2100)
        string("other.context_length"); buffer.putInt(4).putInt(256)
        string("general.architecture"); buffer.putInt(8); string("llama")
        val result = scan()
        assertTrue(result.complete)
        assertEquals("llama", result.architecture)
        assertEquals(2100, result.trainedContext)
        assertEquals(2048, result.suggestedContext(4096))
        assertEquals(512, result.suggestedContext(512))
        assertNull(result.suggestedContext(null))
    }

    @Test fun recognizesSplitModelWithoutReadingWeights() {
        header(1)
        string("split.count"); buffer.putInt(2).putShort(3)
        val result = scan()
        assertEquals(3, result.parts)
        assertNull(result.suggestedContext(1024))
        assertThrows(IllegalArgumentException::class.java) { result.checkSingleFile() }
        result.copy(parts = 1).checkSingleFile()
        result.copy(parts = null).checkSingleFile()
    }

    @Test fun limitsHugeAndTruncatedArrays() {
        header(1)
        string("array"); buffer.putInt(9).putInt(4).putLong(Long.MAX_VALUE)
        assertFalse(scan().complete)
        buffer.putLong(buffer.position() - 8, 100)
        assertFalse(scan().complete)
    }
}
