package com.localai.workspace

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ModelHeader {
    data class Info(val version: Int, val tensorCount: Long, val metadataCount: Long)
    fun read(input: InputStream): Info {
        val bytes = ByteArray(24)
        var offset = 0
        while (offset < bytes.size) {
            val n = input.read(bytes, offset, bytes.size - offset)
            require(n > 0) { "Incomplete GGUF header" }
            offset += n
        }
        require(bytes.copyOfRange(0, 4).contentEquals(byteArrayOf(71, 71, 85, 70))) {
            "Not a GGUF model"
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(4)
        val version = buffer.int
        require(version == 2 || version == 3) { "Unsupported GGUF version" }
        val tensors = buffer.long
        val metadata = buffer.long
        require(tensors > 0 && metadata >= 0) { "Invalid GGUF counts" }
        return Info(version, tensors, metadata)
    }
}
