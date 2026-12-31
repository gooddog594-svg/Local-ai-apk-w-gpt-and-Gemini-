package com.localai.workspace

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/** Read metadata only. Never allocate a tokenizer array or read tensor weights. */
internal data class GgufInspection(
    val header: ModelHeader.Info,
    val architecture: String?,
    val trainedContext: Int?,
    val parts: Int?,
    val complete: Boolean
) {
    fun checkSingleFile() {
        require((parts ?: 1) <= 1) { "This GGUF is one of $parts shards. Import a complete single-file GGUF for this loader." }
    }

    fun suggestedContext(planned: Int?): Int? {
        if (planned == null || (parts ?: 1) > 1) return null
        return (minOf(planned, trainedContext ?: planned) / 256 * 256).takeIf { it >= 256 }
    }

    companion object {
        fun read(source: InputStream): GgufInspection {
            val stream = DataInputStream(source.buffered())
            val header = ModelHeader.read(stream)
            val numbers = mutableMapOf<String, Int>()
            var arch: String? = null
            var remaining = 32L * 1024 * 1024
            fun consume(n: Long) { require(n in 0..remaining); remaining -= n }
            fun int() = Integer.reverseBytes(stream.readInt().also { consume(4) })
            fun long() = java.lang.Long.reverseBytes(stream.readLong().also { consume(8) })
            fun skip(size: Long) {
                consume(size)
                if (size > 0) {
                    require(stream.skipBytes(size.toInt() - 1) == size.toInt() - 1)
                    stream.readByte()
                }
            }
            fun string(limit: Int): String {
                val size = long()
                require(size in 0..limit.toLong())
                consume(size)
                return ByteArray(size.toInt()).also { stream.readFully(it) }.toString(Charsets.UTF_8)
            }
            fun width(type: Int) = when (type) {
                0, 1, 7 -> 1
                2, 3 -> 2
                4, 5, 6 -> 4
                10, 11, 12 -> 8
                else -> throw IllegalArgumentException("Unsupported metadata type")
            }
            var stringBudget = 500000
            val complete = try {
                require(header.metadataCount <= 4096)
                repeat(header.metadataCount.toInt()) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    val key = string(1024)
                    val type = int()
                    when {
                        type == 8 && key == "general.architecture" -> arch = string(128).takeIf {
                            it.matches(Regex("[a-zA-Z0-9_.-]+"))
                        }
                        type == 8 -> skip(long())
                        type == 9 -> {
                            val item = int()
                            val count = long()
                            require(count in 0..remaining)
                            if (item == 8) {
                                require(count <= stringBudget)
                                stringBudget -= count.toInt()
                                repeat(count.toInt()) {
                                    if (it % 1024 == 0 && Thread.currentThread().isInterrupted) throw InterruptedException()
                                    skip(long())
                                }
                            } else skip(count * width(item))
                        }
                        key == "split.count" || key.endsWith(".context_length") -> {
                            val value = when (type) {
                                2 -> { consume(2); java.lang.Short.reverseBytes(stream.readShort()).toInt() and 65535 }
                                4 -> int()
                                else -> { skip(width(type).toLong()); 0 }
                            }
                            if (value > 0) numbers[key] = value
                        }
                        else -> skip(width(type).toLong())
                    }
                }
                true
            } catch (_: IOException) { false }
            catch (_: IllegalArgumentException) { false }
            return GgufInspection(header, arch, arch?.let { numbers["$it.context_length"] }, numbers["split.count"], complete)
        }
    }
}
