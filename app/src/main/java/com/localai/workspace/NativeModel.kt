package com.localai.workspace

import java.io.File

internal data class InferenceStats(val promptTokens: Long, val outputTokens: Long, val contextCapacity: Long, val prefillUs: Long, val generationUs: Long, val firstTokenUs: Long) {
    private fun rate(tokens: Long, elapsedUs: Long): Double? =
        if (tokens >= 0 && elapsedUs > 0) tokens * 1e6 / elapsedUs else null

    val prefillRate: Double? get() = rate(promptTokens, prefillUs)
    val generationRate: Double? get() = rate(outputTokens, generationUs)
    val firstTokenSeconds: Double? get() = firstTokenUs.takeIf { it >= 0 }?.div(1e6)
    val usedTokens: Long get() = promptTokens + outputTokens
    val contextFraction: Float get() = if (contextCapacity > 0)
        (usedTokens.toDouble() / contextCapacity).coerceIn(0.0, 1.0).toFloat() else 0f

    fun summary(): String = "Prefill: %s · Generation: %s · Context: %d/%d tokens · First token: %s".format(
        prefillRate?.let { "%.1f tok/s".format(it) } ?: "Unavailable",
        generationRate?.let { "%.1f tok/s".format(it) } ?: "Unavailable",
        usedTokens, contextCapacity, firstTokenSeconds?.let { "%.3f s".format(it) } ?: "Unavailable")
}

class NativeModel : AutoCloseable {
    internal var lastStats: InferenceStats? = null
        private set
    private var handle = 0L
    private var context = 0L
    private var activeOptions: InferenceOptions? = null
    private external fun createContext(handle: Long, tokens: Int, threads: Int): Long
    private external fun freeContext(context: Long)
    private external fun open(path: String): Long
    private external fun release(handle: Long)
    private external fun generateNative(
        model: Long, context: Long, roles: IntArray, bodies: Array<ByteArray>,
        maxOutput: Int, contextLimit: Int, metrics: LongArray
    ): ByteArray

    @Synchronized fun generate(messages: List<InferenceMessage>): String {
        val options = checkNotNull(activeOptions) { "No native model loaded" }
        check(isLoaded()) { "No native model loaded" }
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Generation cancelled")
        val prepared = PromptBudget.forLocalChat(messages)
        val roles = prepared.map {
            when (it.role) {
                InferenceMessage.Role.SYSTEM -> 0
                InferenceMessage.Role.USER -> 1
                InferenceMessage.Role.ASSISTANT -> 2
            }
        }.toIntArray()
        val bodies = prepared.map { it.content.toByteArray(Charsets.UTF_8) }.toTypedArray()
        lastStats = null
        val metrics = LongArray(6)
        return generateNative(handle, context, roles, bodies, options.maxOutputTokens, options.contextTokens, metrics)
            .toString(Charsets.UTF_8).also {
                check(it.isNotBlank()) { "Model returned an empty response" }
                lastStats = InferenceStats(metrics[0], metrics[1], metrics[2], metrics[3], metrics[4], metrics[5])
            }
    }

    @Synchronized fun loadAdaptive(file: File, androidContext: android.content.Context, profile: LocalMemoryProfile = LocalMemoryProfile.BALANCED): InferenceOptions {
        require(file.isFile && file.canRead()) { "Model file is unavailable" }
        close()
        val budget = MemoryMonitor.snapshot(androidContext)
        val options = LocalModelPlanner.choose(file.length(), budget, Runtime.getRuntime().availableProcessors(), profile)
            ?: throw IllegalStateException("Insufficient available RAM for this model")
        load(file, options)
        if (Thread.currentThread().isInterrupted) {
            close()
            throw InterruptedException("Model loading cancelled")
        }
        return options
    }

    @Synchronized fun isLoaded(): Boolean = handle != 0L && context != 0L

    @Synchronized fun load(file: File, options: InferenceOptions = InferenceOptions()) {
        require(file.isFile && file.canRead()) { "Model file is unavailable" }
        file.inputStream().use { ModelHeader.read(it) }
        try {
            System.loadLibrary("localai")
        } catch (e: UnsatisfiedLinkError) {
            throw IllegalStateException("Native inference library is not included in this build", e)
        }
        close()
        handle = open(file.absolutePath)
        check(handle != 0L) { "Native model loading failed" }
        try {
            context = createContext(handle, options.contextTokens, options.threads)
            check(context != 0L) { "Unable to allocate inference context" }
            activeOptions = options
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    @Synchronized fun configuration(): InferenceOptions? = activeOptions

    @Synchronized override fun close() {
        activeOptions = null
        lastStats = null
        if (context != 0L) {
            freeContext(context)
            context = 0L
        }
        if (handle != 0L) {
            release(handle)
            handle = 0L
        }
    }
}
