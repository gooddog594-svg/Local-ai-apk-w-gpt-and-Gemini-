package com.localai.workspace

import java.io.File

class NativeModel : AutoCloseable {
    private var handle = 0L
    private external fun open(path: String): Long
    private external fun release(handle: Long)

    @Synchronized fun load(file: File) {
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
    }

    @Synchronized override fun close() {
        if (handle != 0L) {
            release(handle)
            handle = 0L
        }
    }
}
