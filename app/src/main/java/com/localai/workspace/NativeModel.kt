package com.localai.workspace

import java.io.File

internal data class InferenceStats(val promptTokens: Long, val outputTokens: Long, val contextCapacity: Long, val prefillUs: Long, val generationUs: Long, val firstTokenUs: Long, val nativeOmittedMessages: Long = 0) {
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
    internal var backendDescription: String? = null
        private set
    private var gpuJournal: GpuOperationJournal? = null
    private var gpuWeightBytes = 0L
    private var handle = 0L
    private var context = 0L
    private var activeOptions: InferenceOptions? = null
    private var loadedThreadCeiling = 0
    private external fun createContext(handle: Long, tokens: Int, threads: Int): Long
    private external fun modelMemoryShape(handle: Long): LongArray
    private external fun freeContext(context: Long)
    private external fun setContextThreads(context: Long, threads: Int): Int
    private external fun open(path: String): Long
    private external fun openAcceleratedMeasured(path: String, layers: Int, allocation: LongArray): Long
    private external fun release(handle: Long)
    private external fun generateNative(
        model: Long, context: Long, roles: IntArray, bodies: Array<ByteArray>,
        maxOutput: Int, contextLimit: Int, metrics: LongArray, observer: PartialGenerationObserver?
    ): ByteArray

    @Synchronized fun generate(messages: List<InferenceMessage>): String = generate(messages, null)

    @Synchronized internal fun generate(messages: List<InferenceMessage>, observer: PartialGenerationObserver?): String {
        val options = checkNotNull(activeOptions) { "No native model loaded" }
        check(isLoaded()) { "No native model loaded" }
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Generation cancelled")
        lastStats = null
        val prepared = PromptBudget.forLocalChat(messages)
        val roles = prepared.map {
            when (it.role) {
                InferenceMessage.Role.SYSTEM -> 0
                InferenceMessage.Role.USER -> 1
                InferenceMessage.Role.ASSISTANT -> 2
            }
        }.toIntArray()
        val bodies = prepared.map { it.content.toByteArray(Charsets.UTF_8) }.toTypedArray()
        val metrics = LongArray(7)
        val generate = { generateNative(handle, context, roles, bodies, options.maxOutputTokens, options.contextTokens, metrics, observer) }
        val output = gpuJournal?.run(generate) ?: generate()
        return output.toString(Charsets.UTF_8).also {
                check(it.isNotBlank()) { "Model returned an empty response" }
                lastStats = InferenceStats(metrics[0], metrics[1], metrics[2], metrics[3], metrics[4], metrics[5], metrics[6])
            }
    }

    private fun thermalStatus(app: android.content.Context): Int =
        if (android.os.Build.VERSION.SDK_INT >= 29) app.getSystemService(android.os.PowerManager::class.java).currentThermalStatus else 0

    @Synchronized fun loadAdaptive(file: File, androidContext: android.content.Context, profile: LocalMemoryProfile = LocalMemoryProfile.BALANCED, allowGpu: Boolean = false, offload: GpuOffloadProfile = GpuOffloadProfile.BALANCED): InferenceOptions {
        require(file.isFile && file.canRead()) { "Model file is unavailable" }
        close()
        val before = MemoryMonitor.snapshot(androidContext)
        val rawCpus = Runtime.getRuntime().availableProcessors()
        val thermal = thermalStatus(androidContext)
        val saving = androidContext.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
        LocalResourcePolicy.checkReady(before.lowMemory, thermal)
        val cpus = LocalResourcePolicy.cpuBudget(rawCpus, thermal, saving)
        val gpuPermitted = allowGpu && thermal < 3 && !saving
        check(LocalModelPlanner.choose(file.length(), before, cpus, profile) != null) { "Insufficient available RAM for this model" }
        val decision = GpuLoadPolicy.decide(
            BuildConfig.VULKAN_ENABLED && gpuPermitted,
            BuildConfig.VULKAN_ENABLED && gpuPermitted && HardwareCapabilities.detect(androidContext).vulkanAdvertised,
            file.length(), before, cpus, profile, offload
        )
        val layers = decision.layers
        if (layers > 0) {
            try {
                val journal = AndroidGpuJournal.get(androidContext)
                val options = journal.run { loadAdaptiveAttempt(file, androidContext, profile, before, cpus, layers) }
                gpuJournal = journal
                backendDescription = "Vulkan model buffers allocated (${if (offload == GpuOffloadProfile.FULL) "all layers requested" else "$layers layers requested"}) · ~%.1f MiB GPU weight buffers".format(gpuWeightBytes / 1048576.0)
                return options
            } catch (e: IllegalStateException) {
                // Only retry a normal loader/context rejection, not Java OOM,
                // native crashes, interrupted requests or arbitrary exceptions.
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Model loading cancelled")
                val fresh = MemoryMonitor.snapshot(androidContext)
                val currentHeat = thermalStatus(androidContext)
                LocalResourcePolicy.checkReady(fresh.lowMemory, currentHeat)
                val fallbackCpus = LocalResourcePolicy.cpuBudget(rawCpus, currentHeat,
                    androidContext.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode)
                check(LocalModelPlanner.choose(file.length(), fresh, fallbackCpus, profile) != null) {
                    "GPU loading failed and there is insufficient RAM for CPU fallback"
                }
                val options = loadAdaptiveAttempt(file, androidContext, profile, fresh, fallbackCpus, 0)
                backendDescription = "CPU (GPU load rejected)"
                return options
            }
        }
        val options = loadAdaptiveAttempt(file, androidContext, profile, before, cpus, 0)
        backendDescription = if (BuildConfig.VULKAN_ENABLED && allowGpu && !gpuPermitted) "CPU (thermal or power saving limit at load)" else if (BuildConfig.VULKAN_ENABLED && allowGpu) "CPU (${decision.reason.description})" else "CPU"
        return options
    }

    private fun loadAdaptiveAttempt(file: File, androidContext: android.content.Context,
        profile: LocalMemoryProfile, before: MemoryBudget, cpus: Int, gpuLayers: Int): InferenceOptions {
        try {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Model loading cancelled")
            openModel(file, gpuLayers)
            val values = modelMemoryShape(handle)
            val shape = ModelMemoryShape(values.getOrElse(0) { 0 }.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), values.getOrElse(1) { 0 })
            val after = MemoryMonitor.snapshot(androidContext)
            val candidates = LocalModelPlanner.candidates(file.length(), before, cpus, profile, shape).filter {
                after.fits(LocalModelPlanner.estimate(0, it.contextTokens, shape.usableBytesPerToken))
            }
            check(candidates.isNotEmpty()) { "Insufficient available RAM for this model context" }
            var failure: Exception? = null
            for (options in candidates) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Model loading cancelled")
                // Other apps may consume RAM between attempts. Recheck before each allocation.
                val current = MemoryMonitor.snapshot(androidContext)
                val heat = thermalStatus(androidContext)
                LocalResourcePolicy.checkReady(current.lowMemory, heat)
                val saving = androidContext.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
                check(gpuLayers == 0 || (heat < 3 && !saving)) { "GPU load paused by Android resource limits" }
                val adjusted = options.copy(threads = minOf(options.threads,
                    profile.threads(LocalResourcePolicy.cpuBudget(cpus, heat, saving))))
                if (!current.fits(LocalModelPlanner.estimate(0, options.contextTokens, shape.usableBytesPerToken))) continue
                try {
                    allocateContext(adjusted)
                } catch (e: IllegalStateException) {
                    // A normal native allocation rejection may permit a smaller context. Do not retry OOM or cancellation.
                    if (gpuLayers > 0) throw e
                    failure = e
                    if (context != 0L) { freeContext(context); context = 0L }
                    if (MemoryMonitor.snapshot(androidContext).lowMemory) break
                    continue
                }
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Model loading cancelled")
                return adjusted
            }
            throw IllegalStateException("Could not allocate a safe model context", failure)
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    /** Called by the Android resident backend on its worker before inference, under the model lock. */
    @Synchronized internal fun adaptForNextRequest(file: File, app: android.content.Context, profile: LocalMemoryProfile) {
        check(isLoaded()) { "No native model loaded" }
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Generation cancelled")
        val power = app.getSystemService(android.os.PowerManager::class.java)
        val cpus = Runtime.getRuntime().availableProcessors()
        fun decision() = LocalResourcePolicy.residentDecision(
            loadedThreadCeiling, cpus, profile, gpuWeightBytes > 0,
            MemoryMonitor.snapshot(app).lowMemory, thermalStatus(app), power.isPowerSaveMode)
        var next = decision()
        if (next.reloadCpu) {
            // No second resident model: loadAdaptive closes the existing GPU weights first.
            loadAdaptive(file, app, profile, allowGpu = false)
            backendDescription = "CPU (GPU released for Android resource limits)"
            next = decision()
            check(!next.reloadCpu)
        }
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Generation cancelled")
        val options = checkNotNull(activeOptions)
        if (options.threads != next.threads) {
            check(setContextThreads(context, next.threads) == next.threads) { "Native thread update failed" }
            activeOptions = options.copy(threads = next.threads)
        }
    }

    @Synchronized fun isLoaded(): Boolean = handle != 0L && context != 0L

    @Synchronized fun load(file: File, options: InferenceOptions = InferenceOptions()) {
        openModel(file)
        try { allocateContext(options); backendDescription = "CPU" } catch (e: Throwable) { close(); throw e }
    }

    private fun openModel(file: File, gpuLayers: Int = 0) {
        require(file.isFile && file.canRead()) { "Model file is unavailable" }
        file.inputStream().use { GgufInspection.read(it).checkSingleFile() }
        try {
            System.loadLibrary("localai")
        } catch (e: UnsatisfiedLinkError) {
            throw IllegalStateException("Native inference library is not included in this build", e)
        }
        close()
        if (gpuLayers > 0) {
            val allocation = LongArray(1)
            handle = openAcceleratedMeasured(file.absolutePath, gpuLayers, allocation)
            gpuWeightBytes = allocation[0]
            check(handle == 0L || gpuWeightBytes > 0) { "GPU allocation report missing" }
        } else handle = open(file.absolutePath)
        check(handle != 0L) { "Native model loading failed" }
    }

    private fun allocateContext(options: InferenceOptions) {
        context = createContext(handle, options.contextTokens, options.threads)
        check(context != 0L) { "Unable to allocate inference context" }
        activeOptions = options
        loadedThreadCeiling = options.threads
    }

    @Synchronized fun configuration(): InferenceOptions? = activeOptions

    @Synchronized override fun close() {
        activeOptions = null
        loadedThreadCeiling = 0
        gpuJournal = null
        gpuWeightBytes = 0L
        backendDescription = null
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
