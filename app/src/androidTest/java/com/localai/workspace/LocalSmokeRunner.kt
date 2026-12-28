package com.localai.workspace

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import java.io.File

class LocalSmokeRunner : Instrumentation() {
    private var modelName = ""
    private var requestedBackend = "cpu"
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        modelName = arguments?.getString("model").orEmpty()
        requestedBackend = arguments?.getString("backend") ?: "cpu"
        start()
    }
    override fun onStart() {
        val result = Bundle()
        try {
            require(BuildConfig.NATIVE_ENABLED) { "Native APK required" }
            require(requestedBackend in setOf("cpu", "vulkan")) { "backend must be cpu or vulkan" }
            if (requestedBackend == "vulkan") require(BuildConfig.VULKAN_ENABLED) { "Vulkan-enabled APK required" }
            require(modelName.matches(Regex("[A-Za-z0-9._-]+\\.gguf"))) { "Supply a model filename" }
            val dir = File(targetContext.filesDir, "models").canonicalFile
            val model = File(dir, modelName).canonicalFile
            require(model.parentFile == dir && model.isFile) { "Import the GGUF into app storage first" }
            NativeModel().use { engine ->
                val start = android.os.SystemClock.elapsedRealtime()
                val options = engine.loadAdaptive(model, targetContext, allowGpu = requestedBackend == "vulkan")
                val backend = checkNotNull(engine.backendDescription) { "No resident backend" }
                if (requestedBackend == "vulkan") {
                    check(backend.startsWith("Vulkan model buffers allocated")) { "GPU request did not allocate Vulkan model weights: $backend" }
                } else check(backend == "CPU") { "CPU request selected an unexpected backend: $backend" }
                val loaded = android.os.SystemClock.elapsedRealtime()
                val first = InferenceMessage(InferenceMessage.Role.USER, "Say hello in one short sentence.")
                val reply = engine.generate(listOf(first))
                check(reply.isNotBlank())
                val firstStats = checkNotNull(engine.lastStats) { "First turn statistics missing" }
                val followUp = engine.generate(listOf(first, InferenceMessage(InferenceMessage.Role.ASSISTANT, reply), InferenceMessage(InferenceMessage.Role.USER, "Say goodbye.")))
                check(followUp.isNotBlank())
                val secondStats = checkNotNull(engine.lastStats) { "Second turn statistics missing" }
                check(engine.backendDescription == backend && engine.isLoaded()) { "Resident backend changed between turns" }
                check(firstStats.promptTokens > 0 && firstStats.outputTokens > 0 && secondStats.promptTokens > 0 && secondStats.outputTokens > 0) { "Invalid token statistics" }
                result.putString("stream", "Local generation and second-turn context smoke test passed.\nLoad: ${loaded - start} ms; generation: ${android.os.SystemClock.elapsedRealtime() - loaded} ms; context: ${options.contextTokens}; threads: ${options.threads}\nBackend: $backend\nTurn 1: ${firstStats.summary()}\nTurn 2: ${secondStats.summary()}\n")
            }
            finish(Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            result.putString("stream", "Local smoke test failed: ${e.message}\n")
            finish(Activity.RESULT_CANCELED, result)
        }
    }
}
