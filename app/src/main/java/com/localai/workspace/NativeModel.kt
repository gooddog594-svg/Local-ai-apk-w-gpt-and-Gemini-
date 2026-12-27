package com.localai.workspace

import java.io.File

class NativeModel : AutoCloseable {
    private var handle = 0L
    private var context = 0L
    private external fun createContext(handle: Long, tokens: Int, threads: Int): Long
    private external fun freeContext(context: Long)
    private external fun open(path: String): Long
    private external fun release(handle: Long)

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
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    @Synchronized override fun close() {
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
