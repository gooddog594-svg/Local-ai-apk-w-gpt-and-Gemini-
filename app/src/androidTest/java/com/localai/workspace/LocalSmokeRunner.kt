package com.localai.workspace

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import java.io.File

class LocalSmokeRunner : Instrumentation() {
    private var modelName = ""
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        modelName = arguments?.getString("model").orEmpty()
        start()
    }
    override fun onStart() {
        val result = Bundle()
        try {
            require(BuildConfig.NATIVE_ENABLED) { "Native APK required" }
            require(modelName.matches(Regex("[A-Za-z0-9._-]+\\.gguf"))) { "Supply a model filename" }
            val dir = File(targetContext.filesDir, "models").canonicalFile
            val model = File(dir, modelName).canonicalFile
            require(model.parentFile == dir && model.isFile) { "Import the GGUF into app storage first" }
            NativeModel().use { engine ->
                val start = android.os.SystemClock.elapsedRealtime()
                val options = engine.loadAdaptive(model, targetContext)
                val loaded = android.os.SystemClock.elapsedRealtime()
                val first = InferenceMessage(InferenceMessage.Role.USER, "Say hello in one short sentence.")
                val reply = engine.generate(listOf(first))
                check(reply.isNotBlank())
                val followUp = engine.generate(listOf(first, InferenceMessage(InferenceMessage.Role.ASSISTANT, reply), InferenceMessage(InferenceMessage.Role.USER, "Say goodbye.")))
                check(followUp.isNotBlank())
                result.putString("stream", "Local generation and second-turn context smoke test passed.\nLoad: ${loaded - start} ms; generation: ${android.os.SystemClock.elapsedRealtime() - loaded} ms; context: ${options.contextTokens}; threads: ${options.threads}\n")
            }
            finish(Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            result.putString("stream", "Local smoke test failed: ${e.message}\n")
            finish(Activity.RESULT_CANCELED, result)
        }
    }
}
