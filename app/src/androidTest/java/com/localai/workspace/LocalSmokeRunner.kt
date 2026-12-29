package com.localai.workspace

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import java.io.File

class LocalSmokeRunner : Instrumentation() {
    private var recoveryOnly = false
    private var modelName = ""
    private var requestedBackend = "cpu"
    private var requestedOffload = "BALANCED"
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        recoveryOnly = arguments?.getString("recovery_only") == "true"
        modelName = arguments?.getString("model").orEmpty()
        requestedBackend = arguments?.getString("backend") ?: "cpu"
        requestedOffload = arguments?.getString("offload") ?: "BALANCED"
        start()
    }
    private fun testResponseRecovery() {
        val name = "recovery-smoke-" + java.util.UUID.randomUUID() + ".db"
        try {
            // Construct the exact prior schema and ensure migration preserves the existing message.
            targetContext.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY, body TEXT NOT NULL, provider TEXT NOT NULL)")
                db.execSQL("INSERT INTO messages(body,provider) VALUES('Question','Local')")
                db.version = 1
            }
            ChatStore(targetContext, name).use { store ->
                check(store.load() == listOf("Question" to "Local"))
                val anchor = store.requestAnchor()
                store.stagePartialResponse(anchor, "Incomplete snapshot")
                check(store.loadPartialResponse()?.text == "Incomplete snapshot")
                store.stageResponse(anchor, "Completed answer", "AI:Local")
                check(store.loadPartialResponse() == null)
                // Simulate a process interruption before the final append.
            }
            ChatStore(targetContext, name).use { store ->
                check(store.recoverResponse())
                check(!store.recoverResponse())
                check(store.load() == listOf("Question" to "Local", "Completed answer" to "AI:Local"))
                check(store.loadPartialResponse() == null)
                store.save("Interrupted", "Local")
                store.stagePartialResponse(store.requestAnchor(), "Recovered fragment")
            }
            ChatStore(targetContext, name).use { store ->
                val recovered = checkNotNull(store.loadPartialResponse())
                check(recovered.text == "Recovered fragment")
                val history = store.acceptPartialResponse(recovered)
                check(history.last() == ("[Recovered incomplete local reply]\nRecovered fragment" to "AI:Local"))
                check(store.loadPartialResponse() == null)
                store.save("Next", "Local")
                val anchor = store.requestAnchor()
                store.stageResponse(anchor, "Stale answer", "AI:Local")
                store.save("Different message", "Local")
                check(runCatching { store.recoverResponse() }.isFailure)
                check(store.load().none { it.first == "Stale answer" })
            }
        } finally { targetContext.deleteDatabase(name) }
    }
    private fun testV2Migration() {
        val name = "recovery-v2-" + java.util.UUID.randomUUID() + ".db"
        try {
            targetContext.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY, body TEXT NOT NULL, provider TEXT NOT NULL)")
                db.execSQL("CREATE TABLE response_checkpoint(slot INTEGER PRIMARY KEY CHECK(slot=1), user_id INTEGER NOT NULL, body TEXT NOT NULL, provider TEXT NOT NULL)")
                db.execSQL("INSERT INTO messages(id,body,provider) VALUES(1,'Saved question','Local')")
                db.execSQL("INSERT INTO response_checkpoint(slot,user_id,body,provider) VALUES(1,1,'Saved answer','AI:Local')")
                db.version = 2
            }
            ChatStore(targetContext, name).use { store ->
                check(store.recoverResponse())
                check(store.load() == listOf("Saved question" to "Local", "Saved answer" to "AI:Local"))
                store.save("Next", "Local")
                store.stagePartialResponse(store.requestAnchor(), "New fragment")
                check(store.loadPartialResponse()?.text == "New fragment")
            }
        } finally { targetContext.deleteDatabase(name) }
    }

    private fun testRepositoryBackup() {
        val directory = File(targetContext.cacheDir, "repository-smoke-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val secret = "repository instrumentation".toCharArray()
        try {
            val file = GitHubFile(GitHubTarget("example/repository", "main"), "README.md", WorkspaceReview.gitBlobHash("old"), "old")
            val snapshot = GitHubWorkspaceSnapshot(listOf(GitHubStagedFile(file, "new")), listOf(file))
            val encoded = EncryptedGitHubBackup.encode(snapshot, secret)
            val decoded = EncryptedGitHubBackup.decode(java.io.ByteArrayInputStream(encoded), secret)
            val storage = GitHubWorkspaceStore(directory)
            storage.restoreBackup(decoded)
            check(storage.load() == snapshot)
            storage.restoreBackup(decoded)
            check(runCatching { storage.restoreBackup(GitHubWorkspaceSnapshot()) }.isFailure)
            check(storage.load() == snapshot)
        } finally { secret.fill('\u0000'); directory.deleteRecursively() }
    }

    private fun testAndroidBackupAndStartup() {
        val messages = listOf("Device fixture" to "Local", "Device answer" to "AI:Local")
        val passphrase = "instrumentation secret".toCharArray()
        try {
            val encoded = EncryptedChatBackup.encode(messages, passphrase)
            check(EncryptedChatBackup.decode(java.io.ByteArrayInputStream(encoded), passphrase) == messages)
            check(runCatching { EncryptedChatBackup.decode(java.io.ByteArrayInputStream(encoded), "wrong password".toCharArray()) }.isFailure)
        } finally { passphrase.fill('\u0000') }
        val activity = startActivitySync(android.content.Intent(targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            waitForIdleSync()
            check(!activity.isFinishing)
            runOnMainSync { check(ModelTransferService.beginReview(activity) {}) }
            val deadline = android.os.SystemClock.elapsedRealtime() + 10000
            var active = false
            while (!active && android.os.SystemClock.elapsedRealtime() < deadline) {
                runOnMainSync { active = ModelTransferService.isReviewForeground() }
                if (!active) Thread.sleep(100)
            }
            check(active) { "Foreground review service did not start" }
            runOnMainSync {
                ModelTransferService.end()
                check(ModelTransferService.isReviewForeground()) { "Transfer release stopped a review" }
                ModelTransferService.endReview()
                check(!ModelTransferService.isReviewForeground())
            }
        } finally {
            runOnMainSync { ModelTransferService.endAll() }
            runOnMainSync { activity.finish() }
            waitForIdleSync()
        }
    }
    override fun onStart() {
        val result = Bundle()
        try {
            testResponseRecovery()
            if (recoveryOnly) {
                testV2Migration()
                testRepositoryBackup()
                testAndroidBackupAndStartup()
                result.putString("stream", "SQLite v1 migration, response crash recovery, encrypted backup and Android activity startup smoke test passed.\n")
                finish(Activity.RESULT_OK, result)
                return
            }
            require(BuildConfig.NATIVE_ENABLED) { "Native APK required" }
            require(requestedBackend in setOf("cpu", "vulkan")) { "backend must be cpu or vulkan" }
            val offload = GpuOffloadProfile.entries.firstOrNull { it.name == requestedOffload }
                ?: error("offload must be LOW, BALANCED, HIGH, or FULL")
            if (requestedBackend == "vulkan") require(BuildConfig.VULKAN_ENABLED) { "Vulkan-enabled APK required" }
            require(modelName.matches(Regex("[A-Za-z0-9._-]+\\.gguf"))) { "Supply a model filename" }
            val dir = File(targetContext.filesDir, "models").canonicalFile
            val model = File(dir, modelName).canonicalFile
            require(model.parentFile == dir && model.isFile) { "Import the GGUF into app storage first" }
            NativeModel().use { engine ->
                val start = android.os.SystemClock.elapsedRealtime()
                val options = engine.loadAdaptive(model, targetContext, allowGpu = requestedBackend == "vulkan", offload = offload)
                val backend = checkNotNull(engine.backendDescription) { "No resident backend" }
                if (requestedBackend == "vulkan") {
                    check(backend.startsWith("Vulkan model buffers allocated")) { "GPU request did not allocate Vulkan model weights: $backend" }
                    val requestedLabel = if (offload == GpuOffloadProfile.FULL) "all layers requested" else "${offload.layerCap} layers requested"
                    check(backend.contains(requestedLabel)) { "Unexpected GPU request: $backend" }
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
