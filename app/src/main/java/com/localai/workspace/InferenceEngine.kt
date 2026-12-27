package com.localai.workspace

import java.io.File
import kotlinx.coroutines.flow.Flow

data class InferenceOptions(
    val contextTokens: Int = 1024,
    val maxOutputTokens: Int = 256,
    val threads: Int = 2
) {
    init {
        require(contextTokens in 256..32768)
        require(maxOutputTokens in 1 until contextTokens)
        require(threads in 1..8)
    }
}

data class InferenceMessage(val role: Role, val content: String) {
    enum class Role { SYSTEM, USER, ASSISTANT }
}

/** Implementations own native resources and must release them on close.
 * Generation must stop on coroutine cancellation. No network fallback.
 */
interface LocalInferenceEngine : AutoCloseable {
    suspend fun load(model: File, options: InferenceOptions)
    fun generate(messages: List<InferenceMessage>): Flow<String>
    suspend fun unload()
}
