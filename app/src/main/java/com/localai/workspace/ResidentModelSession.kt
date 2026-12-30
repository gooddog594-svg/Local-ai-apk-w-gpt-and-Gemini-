package com.localai.workspace

import java.io.File

internal interface ResidentBackend : AutoCloseable {
    val stats: InferenceStats? get() = null
    val backendDescription: String? get() = null
    fun load(file: File)
    fun generate(history: List<InferenceMessage>): String
}

internal class AndroidResidentBackend(private val context: android.content.Context,
    private val profile: LocalMemoryProfile = LocalMemoryProfile.BALANCED,
    private val allowGpu: Boolean = false,
    private val offload: GpuOffloadProfile = GpuOffloadProfile.BALANCED) : ResidentBackend {
    private val engine = NativeModel()
    override val stats: InferenceStats? get() = engine.lastStats
    override val backendDescription: String? get() = engine.backendDescription
    override fun load(file: File) { engine.loadAdaptive(file, context, profile, allowGpu, offload) }
    override fun generate(history: List<InferenceMessage>) = engine.generate(history)
    override fun close() { engine.close() }
}

/** Owns at most one loaded GGUF and context. Invoke blocking methods off the UI thread.
 * The native bridge resets token memory per request; weights and context are reused.
 */
internal class ResidentModelSession(private val factory: () -> ResidentBackend) : AutoCloseable {
    private var backend: ResidentBackend? = null
    @Volatile var loadedPath: String? = null
        private set
    @Volatile var backendDescription: String? = null
        private set
    @Volatile var lastStats: InferenceStats? = null
        private set
    @Volatile var lastLoadMillis: Long? = null
        private set
    @Volatile private var closed = false

    @Synchronized
    fun generate(file: File, history: List<InferenceMessage>): String {
        check(!closed) { "Local model session closed" }
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Local request cancelled")
        lastStats = null
        lastLoadMillis = null
        // Reject invalid input before loading or touching a resident native context.
        PromptBudget.forLocalChat(history)
        ensureLoaded(file)
        try {
            val response = checkNotNull(backend).generate(history)
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Local request cancelled")
            lastStats = backend?.stats
            return response
        } catch (cancelled: InterruptedException) {
            // Native cancellation is checked between completed decode calls.
            // The next request clears token memory; keep the mapped weights.
            lastStats = null
            throw cancelled
        } catch (error: Throwable) {
            // After partial/failed native evaluation, discard the context rather
            // than assume it is safe to reuse for the next request.
            unloadLocked()
            throw error
        }
    }

    /** Explicit one-turn recovery. Release the resident weights before opening a temporary backend. */
    @Synchronized
    fun retryOnce(file: File, history: List<InferenceMessage>, recovery: () -> ResidentBackend): String {
        check(!closed) { "Local model session closed" }
        require(history.size == 1 && history.single().role == InferenceMessage.Role.USER)
        PromptBudget.forLocalChat(history)
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Retry cancelled")
        unloadLocked()
        return ResidentModelSession(recovery).use { it.generate(file, history) }
    }

    /** Warm up a selected model without generating a chat response. */
    @Synchronized
    fun preload(file: File): Long? {
        check(!closed) { "Local model session closed" }
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Model loading cancelled")
        lastLoadMillis = null
        if (loadedPath != file.absolutePath) lastStats = null
        ensureLoaded(file)
        return lastLoadMillis
    }

    private fun ensureLoaded(file: File) {
        val path = file.absolutePath
        if (backend == null || loadedPath != path) {
            unloadLocked()
            val candidate = factory()
            try {
                val loadStarted = System.nanoTime()
                candidate.load(file)
                val loadMillis = (System.nanoTime() - loadStarted) / 1_000_000L
                check(!closed) { "Local model session closed" }
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Model loading cancelled")
                backend = candidate
                backendDescription = candidate.backendDescription
                loadedPath = path
                lastLoadMillis = loadMillis
            } catch (error: Throwable) {
                candidate.close()
                throw error
            }
        }
    }

    @Synchronized
    fun unloadIf(path: String) {
        if (loadedPath == path) unloadLocked()
    }

    @Synchronized fun unload() = unloadLocked()

    private fun unloadLocked() {
        val previous = backend
        backend = null
        loadedPath = null
        backendDescription = null
        lastStats = null
        lastLoadMillis = null
        previous?.close()
    }

    override fun close() {
        closed = true
        unload()
    }
}
