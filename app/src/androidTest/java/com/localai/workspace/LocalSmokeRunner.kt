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
                store.recordAttempt(anchor, RequestAttempt("Local", "test.gguf", RecoveryContext.RECENT, false))
                store.stageResponse(anchor, "Completed answer", "AI:Local")
                // Simulate a process interruption before the final append.
            }
            ChatStore(targetContext, name).use { store ->
                check(store.recoverResponse())
                check(!store.recoverResponse())
                check(store.interruptedAttempt() == null)
                check(store.load() == listOf("Question" to "Local", "Completed answer" to "AI:Local"))
                store.save("Next", "Local")
                val anchor = store.requestAnchor()
                store.stageResponse(anchor, "Stale answer", "AI:Local")
                check(runCatching { store.save("Different message", "Local") }.isFailure)
                check(runCatching { store.stageResponse(anchor, "Replacement", "AI:Local") }.isFailure)
                check(runCatching { store.restoreBackup(store.load() + ("Different message" to "Local")) }.isFailure)
                check(store.recoverResponse())
                check(!store.recoverResponse())
                check(store.load().last() == ("Stale answer" to "AI:Local"))
                check(store.load().none { it.first == "Replacement" || it.first == "Different message" })
                store.save("After recovery", "Local")
                check(store.load().last() == ("After recovery" to "Local"))
            }
        } finally { targetContext.deleteDatabase(name) }
    }
    private fun testRequestRecovery() {
        val name = "request-smoke-" + java.util.UUID.randomUUID() + ".db"
        val attempt = RequestAttempt("Gemini", "test-model", RecoveryContext.LATEST_ONLY, true)
        try {
            // Version 2 already stored completed responses; verify additive migration.
            targetContext.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY, body TEXT NOT NULL, provider TEXT NOT NULL)")
                db.execSQL("CREATE TABLE response_checkpoint(slot INTEGER PRIMARY KEY CHECK(slot=1), user_id INTEGER NOT NULL, body TEXT NOT NULL, provider TEXT NOT NULL)")
                db.execSQL("INSERT INTO messages(body,provider) VALUES('Question','Gemini')")
                db.version = 2
            }
            var oldAnchor = 0L
            ChatStore(targetContext, name).use { store ->
                check(store.interruptedAttempt() == null)
                oldAnchor = store.requestAnchor()
                store.recordAttempt(oldAnchor, attempt)
                check(store.interruptedAttempt() == attempt)
            }
            ChatStore(targetContext, name).use { store ->
                check(store.load() == listOf("Question" to "Gemini"))
                check(store.interruptedAttempt() == attempt)
                check(!store.recoverResponse())
                val retry = RequestAttempt("Local", "model.gguf", RecoveryContext.CPU_SINGLE, false)
                store.recordAttempt(oldAnchor, retry)
                check(store.interruptedAttempt() == retry)
                store.save("New question", "Local")
                check(store.interruptedAttempt() == null)
                check(runCatching { store.recordAttempt(oldAnchor, attempt) }.isFailure)
                store.recordAttempt(store.requestAnchor(), retry)
                store.restoreBackup(store.load() + ("Imported message" to "Local"))
                check(store.interruptedAttempt() == null)
                store.recordAttempt(store.requestAnchor(), retry)
                store.stageResponse(store.requestAnchor(), "Reply", "AI:Local")
                check(store.interruptedAttempt() == null)
                check(store.recoverResponse())
                check(store.interruptedAttempt() == null)
                check(store.load().last() == ("Reply" to "AI:Local"))
            }
        } finally { targetContext.deleteDatabase(name) }
    }
    private fun testPartialRecovery() {
        val name = "partial-smoke-" + java.util.UUID.randomUUID() + ".db"
        try {
            // Version 3 had a request checkpoint but no partial text.
            targetContext.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY, body TEXT NOT NULL, provider TEXT NOT NULL)")
                db.execSQL("CREATE TABLE response_checkpoint(slot INTEGER PRIMARY KEY CHECK(slot=1), user_id INTEGER NOT NULL, body TEXT NOT NULL, provider TEXT NOT NULL)")
                db.execSQL("CREATE TABLE request_checkpoint(slot INTEGER PRIMARY KEY CHECK(slot=1), user_id INTEGER NOT NULL, provider TEXT NOT NULL, model TEXT NOT NULL, context_mode TEXT NOT NULL, attachment INTEGER NOT NULL CHECK(attachment IN (0,1)))")
                db.execSQL("INSERT INTO messages(body,provider) VALUES('Question','Local')")
                db.version = 3
            }
            val attempt = RequestAttempt("Local", "model.gguf", RecoveryContext.RECENT, false)
            ChatStore(targetContext, name).use { store ->
                val anchor = store.requestAnchor()
                store.recordAttempt(anchor, attempt)
                store.savePartial(anchor, PartialReply("First", 8))
                store.savePartial(anchor, PartialReply("First and second", 32))
                check(runCatching { store.savePartial(anchor, PartialReply("Stale", 8)) }.isFailure)
            }
            ChatStore(targetContext, name).use { store ->
                check(store.load() == listOf("Question" to "Local"))
                check(store.partialReply() == PartialReply("First and second", 32))
                val anchor = store.requestAnchor()
                store.recordAttempt(anchor, attempt)
                check(store.partialReply() == null)
                store.savePartial(anchor, PartialReply("Retry", 8))
                store.stageResponse(anchor, "Finished", "AI:Local")
                check(store.partialReply() == null)
                check(store.recoverResponse())
                check(store.load().last() == ("Finished" to "AI:Local"))
                check(runCatching { store.savePartial(anchor, PartialReply("Old", 32)) }.isFailure)
            }
        } finally { targetContext.deleteDatabase(name) }
    }
    private fun testProjectRollback() {
        val dir = File(targetContext.cacheDir, "project-rollback-" + java.util.UUID.randomUUID())
        check(dir.mkdirs())
        try {
            val before = ProjectIndex(listOf(IndexedProjectFile("demo.txt", "before")), 1, 0)
            val after = before.replaceText("demo.txt", "after")
            ProjectIndexStore(dir).apply { save(before); saveEdit(before, after) }
            ProjectIndexStore(dir).apply {
                check(load() == after)
                check(runCatching { saveEdit(before, after) }.isFailure)
                check(undoLastEdit() == before)
                check(load() == before)
                check(runCatching { undoLastEdit() }.isFailure)
                saveEdit(before, after)
                save(ProjectIndex(emptyList(), 0, 0))
                check(runCatching { undoLastEdit() }.isFailure)
                check(load().files.isEmpty())
                val secret = "project-smoke-passphrase".toCharArray()
                try {
                    val snapshot = ProjectIndexBackup.decode(ProjectIndexBackup.encode(after, secret).inputStream(), secret)
                    restoreBackup(snapshot)
                    check(ProjectIndexStore(dir).load() == after)
                    check(runCatching { restoreBackup(before) }.isFailure)
                    check(load() == after)
                    check(runCatching { undoLastEdit() }.isFailure)
                } finally { secret.fill('\u0000') }
            }
        } finally { dir.deleteRecursively() }
    }
    private fun testWorkspaceBackup() {
        val dir = File(targetContext.cacheDir, "workspace-restore-" + java.util.UUID.randomUUID())
        check(dir.mkdirs())
        val password = "smoke-only-passphrase".toCharArray()
        try {
            val target = GitHubTarget("example/repo", "main")
            val file = GitHubFile(target, "demo.txt", "a".repeat(40), "before")
            val original = GitHubWorkspaceSnapshot(
                staged = listOf(GitHubStagedFile(file, "after")),
                context = listOf(file)
            )
            val blob = GitHubWorkspaceBackup.encode(original, password)
            val restored = GitHubWorkspaceBackup.decode(blob.inputStream(), password)
            val store = GitHubWorkspaceStore(dir)
            check(store.load() == GitHubWorkspaceSnapshot())
            store.restoreBackup(restored)
            check(GitHubWorkspaceStore(dir).load() == original)
            check(runCatching { store.restoreBackup(restored) }.isFailure)
            check(store.load() == original)
            blob[blob.lastIndex] = (blob.last().toInt() xor 1).toByte()
            check(runCatching { GitHubWorkspaceBackup.decode(blob.inputStream(), password) }.isFailure)
            check(store.load() == original)
        } finally {
            password.fill('\u0000')
            dir.deleteRecursively()
        }
    }
    override fun onStart() {
        val result = Bundle()
        try {
            testResponseRecovery()
            testRequestRecovery()
            testPartialRecovery()
            testProjectRollback()
            testWorkspaceBackup()
            if (recoveryOnly) {
                result.putString("stream", "SQLite migration, request and response recovery, project edit rollback and encrypted workspace restore smoke tests passed.\n")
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
