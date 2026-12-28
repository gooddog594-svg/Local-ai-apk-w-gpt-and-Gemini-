package com.localai.workspace

import java.io.File

internal interface ResidentBackend : AutoCloseable {
    val stats: InferenceStats? get() = null
    fun load(file: File)
    fun generate(history: List<InferenceMessage>): String
}

internal class AndroidResidentBackend(private val context: android.content.Context) : ResidentBackend {
    private val engine = NativeModel()
    override val stats: InferenceStats? get() = engine.lastStats
    override fun load(file: File) { engine.loadAdaptive(file, context) }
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
        val path = file.absolutePath
        if (backend == null || loadedPath != path) {
            unloadLocked()
            val candidate = factory()
            try {
                val loadStarted = System.nanoTime()
                candidate.load(file)
                lastLoadMillis = (System.nanoTime() - loadStarted) / 1_000_000L
                check(!closed) { "Local model session closed" }
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Model loading cancelled")
                backend = candidate
                loadedPath = path
            } catch (error: Throwable) {
                candidate.close()
                throw error
            }
        }
        try {
            val response = checkNotNull(backend).generate(history)
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Local request cancelled")
            lastStats = backend?.stats
            return response
        } catch (error: Throwable) {
            // After partial/failed native evaluation, discard the context rather
            // than assume it is safe to reuse for the next request.
            unloadLocked()
            throw error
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
        previous?.close()
    }

    override fun close() {
        closed = true
        unload()
    }
}
