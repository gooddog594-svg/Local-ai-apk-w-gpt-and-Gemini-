package com.localai.workspace

import android.os.Bundle
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.app.ActivityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

class ChatStore(context: Context, databaseName: String = "workspace.db"): SQLiteOpenHelper(context, databaseName, null, 4) {
 override fun onCreate(db: SQLiteDatabase) {
  db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY, body TEXT NOT NULL, provider TEXT NOT NULL)")
  createResponseCheckpoint(db)
  createRequestCheckpoint(db)
  createPartialCheckpoint(db)
 }
 override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
  check(oldVersion in 1..3 && newVersion == 4) { "Migration required" }
  if (oldVersion == 1) createResponseCheckpoint(db)
  if (oldVersion <= 2) createRequestCheckpoint(db)
  createPartialCheckpoint(db)
 }
 private fun createResponseCheckpoint(db: SQLiteDatabase) {
  db.execSQL("CREATE TABLE response_checkpoint(slot INTEGER PRIMARY KEY CHECK(slot=1), user_id INTEGER NOT NULL, body TEXT NOT NULL, provider TEXT NOT NULL)")
 }
 private fun createRequestCheckpoint(db: SQLiteDatabase) {
  db.execSQL("CREATE TABLE request_checkpoint(slot INTEGER PRIMARY KEY CHECK(slot=1), user_id INTEGER NOT NULL, provider TEXT NOT NULL, model TEXT NOT NULL, context_mode TEXT NOT NULL, attachment INTEGER NOT NULL CHECK(attachment IN (0,1)))")
 }
 private fun createPartialCheckpoint(db: SQLiteDatabase) {
  db.execSQL("CREATE TABLE partial_checkpoint(slot INTEGER PRIMARY KEY CHECK(slot=1), user_id INTEGER NOT NULL, body TEXT NOT NULL, tokens INTEGER NOT NULL CHECK(tokens BETWEEN 1 AND 2048))")
 }
 private fun localAttempt(db: SQLiteDatabase, anchor: Long): Boolean = db.rawQuery(
  "SELECT 1 FROM request_checkpoint WHERE slot=1 AND user_id=? AND provider='Local'", arrayOf(anchor.toString())).use { it.moveToFirst() }
 internal fun savePartial(anchor: Long, partial: PartialReply) {
  val db = writableDatabase
  db.beginTransaction()
  try {
   check(lastUserId(db) == anchor && !pendingResponse(db) && localAttempt(db, anchor)) { "No matching local request" }
   val previous = db.rawQuery("SELECT tokens FROM partial_checkpoint WHERE slot=1", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
   check(partial.tokens > previous) { "Partial checkpoint is not newer" }
   db.execSQL("INSERT OR REPLACE INTO partial_checkpoint(slot,user_id,body,tokens) VALUES(1,?,?,?)", arrayOf(anchor, partial.body, partial.tokens))
   db.setTransactionSuccessful()
  } finally { db.endTransaction() }
 }
 internal fun partialReply(): PartialReply? {
  val db = readableDatabase
  db.beginTransaction()
  try {
   val anchor = lastUserId(db)
   val partial = if (anchor == null || pendingResponse(db) || !localAttempt(db, anchor)) null else
    db.rawQuery("SELECT body,tokens FROM partial_checkpoint WHERE slot=1 AND user_id=?", arrayOf(anchor.toString())).use {
     if (it.moveToFirst()) PartialReply(it.getString(0), it.getInt(1)) else null
    }
   db.setTransactionSuccessful()
   return partial
  } finally { db.endTransaction() }
 }
 internal fun recordAttempt(anchor: Long, attempt: RequestAttempt) {
  val db = writableDatabase
  db.beginTransaction()
  try {
   check(lastUserId(db) == anchor && !pendingResponse(db)) { "Conversation changed; review before retrying" }
   db.execSQL("DELETE FROM partial_checkpoint WHERE slot=1")
   db.execSQL("INSERT OR REPLACE INTO request_checkpoint(slot,user_id,provider,model,context_mode,attachment) VALUES(1,?,?,?,?,?)",
    arrayOf(anchor, attempt.provider, attempt.model, attempt.context.name, if (attempt.hadAttachment) 1 else 0))
   db.setTransactionSuccessful()
  } finally { db.endTransaction() }
 }
 internal fun interruptedAttempt(): RequestAttempt? {
  val db = readableDatabase
  db.beginTransaction()
  try {
   val anchor = lastUserId(db)
   val attempt = db.rawQuery("SELECT user_id,provider,model,context_mode,attachment FROM request_checkpoint WHERE slot=1", null).use {
    if (!it.moveToFirst() || it.getLong(0) != anchor || pendingResponse(db)) null
    else RequestAttempt(it.getString(1), it.getString(2), RecoveryContext.valueOf(it.getString(3)), it.getInt(4) == 1)
   }
   db.setTransactionSuccessful()
   return attempt
  } finally { db.endTransaction() }
 }
 private fun pendingResponse(db: SQLiteDatabase): Boolean = db.rawQuery("SELECT 1 FROM response_checkpoint WHERE slot=1", null).use { it.moveToFirst() }
 private fun lastUserId(db: SQLiteDatabase): Long? = db.rawQuery("SELECT id,provider FROM messages ORDER BY id DESC LIMIT 1", null).use {
  if (it.moveToFirst() && !it.getString(1).startsWith("AI:")) it.getLong(0) else null
 }
 internal fun requestAnchor(): Long = checkNotNull(lastUserId(readableDatabase)) { "No unanswered user message" }
 internal fun stageResponse(anchor: Long, body: String, provider: String) {
  require(provider in setOf("AI:Local", "AI:Gemini", "AI:OpenAI", "AI:Compatible"))
  require(body.isNotBlank() && body.toByteArray(Charsets.UTF_8).size <= 4 * 1024 * 1024) { "Response exceeds checkpoint limit" }
  val db = writableDatabase
  db.beginTransaction()
  try {
   check(lastUserId(db) == anchor) { "Conversation changed while generating" }
   check(!pendingResponse(db)) { "A completed response is already saved; recover it first" }
   db.execSQL("INSERT INTO response_checkpoint(slot,user_id,body,provider) VALUES(1,?,?,?)", arrayOf(anchor,body,provider))
   db.execSQL("DELETE FROM partial_checkpoint WHERE slot=1")
   db.setTransactionSuccessful()
  } finally { db.endTransaction() }
 }
 /** Append a fully generated response once. A crash before commit leaves the checkpoint intact. */
 internal fun recoverResponse(): Boolean {
  val db = writableDatabase
  db.beginTransaction()
  try {
   val pending = db.rawQuery("SELECT user_id,body,provider FROM response_checkpoint WHERE slot=1", null).use {
    if (it.moveToFirst()) Triple(it.getLong(0), it.getString(1), it.getString(2)) else null
   }
   if (pending == null) { db.setTransactionSuccessful(); return false }
   check(lastUserId(db) == pending.first) { "Saved response conflicts with the current conversation" }
   db.execSQL("INSERT INTO messages(body,provider) VALUES(?,?)", arrayOf(pending.second,pending.third))
   db.execSQL("DELETE FROM response_checkpoint WHERE slot=1")
   db.execSQL("DELETE FROM request_checkpoint WHERE slot=1")
   db.execSQL("DELETE FROM partial_checkpoint WHERE slot=1")
   db.setTransactionSuccessful()
   return true
  } finally { db.endTransaction() }
 }
 fun save(body: String, provider: String) {
  val db = writableDatabase
  db.beginTransaction()
  try {
   check(!pendingResponse(db)) { "Recover the saved response before adding another message" }
   db.execSQL("INSERT INTO messages(body,provider) VALUES(?,?)", arrayOf(body,provider))
   db.execSQL("DELETE FROM request_checkpoint WHERE slot=1")
   db.execSQL("DELETE FROM partial_checkpoint WHERE slot=1")
   db.setTransactionSuccessful()
  } finally { db.endTransaction() }
 }
 fun load(): List<Pair<String,String>> = readableDatabase.rawQuery("SELECT body,provider FROM messages ORDER BY id",null).use { c -> buildList { while(c.moveToNext()) add(c.getString(0) to c.getString(1)) } }
 internal fun restoreBackup(backup: List<Pair<String,String>>): List<Pair<String,String>> {
  val db = writableDatabase
  db.beginTransaction()
  try {
   check(!pendingResponse(db)) { "Recover the saved response before restoring a backup" }
   val current = load()
   val missing = ChatBackup.missingSuffix(current, backup)
   missing.forEach { (body, source) -> db.execSQL("INSERT INTO messages(body,provider) VALUES(?,?)", arrayOf(body,source)) }
   if (missing.isNotEmpty()) {
    db.execSQL("DELETE FROM request_checkpoint WHERE slot=1")
    db.execSQL("DELETE FROM partial_checkpoint WHERE slot=1")
   }
   db.setTransactionSuccessful()
   return current + missing
  } finally { db.endTransaction() }
 }
}

class MainActivity: ComponentActivity() {
 private lateinit var store: ChatStore
 private lateinit var residentSession: ResidentModelSession
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  store = ChatStore(applicationContext).apply { setWriteAheadLoggingEnabled(true) }
  val app = applicationContext
  val prefs = getSharedPreferences("workspace", MODE_PRIVATE)
  val cloudLedger = CloudAttemptLedger(app)
  val recoveredGpu = BuildConfig.VULKAN_ENABLED && AndroidGpuJournal.get(app).recoverOnStartup()
  residentSession = ResidentModelSession {
   AndroidResidentBackend(app, LocalMemoryProfile.fromSaved(prefs.getString("local_memory_profile", null)),
    BuildConfig.VULKAN_ENABLED && prefs.getBoolean("experimental_vulkan", false),
    GpuOffloadProfile.fromSaved(prefs.getString("gpu_offload_profile", null)))
  }
  val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
  setContent {
   MaterialTheme(colorScheme = if(isSystemInDarkTheme()) darkColorScheme(background = Color.Black, surface = Color.Black, surfaceVariant = Color(0xFF303030), primary = Color(0xFFF1F1F1), onPrimary = Color.Black, onSurface = Color(0xFFF1F1F1)) else lightColorScheme(background = Color.White, surface = Color.White, surfaceVariant = Color(0xFFF0F0F0), primary = Color(0xFF252525), onPrimary = Color.White, onSurface = Color(0xFF202020))) {
    var offlineOnly by remember { mutableStateOf(prefs.getBoolean("offline_only", false)) }
    var remoteWritesAllowed by remember { mutableStateOf(prefs.getBoolean("github_manual_writes", true)) }
    var provider by remember { mutableStateOf(if (offlineOnly) "Local" else prefs.getString("provider","Local") ?: "Local") }
    var draft by remember { mutableStateOf(prefs.getString("draft", "") ?: "") }
    var messages by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
    var interruptedAttempt by remember { mutableStateOf<RequestAttempt?>(null) }
    var status by remember { mutableStateOf("Loading saved messages…") }
    var showStatus by remember { mutableStateOf(false) }
    if (showStatus) AlertDialog(onDismissRequest = { showStatus = false }, title = { Text("Status") },
     text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(status)
      var statsSnapshot by remember { mutableStateOf(residentSession.lastStats) }
      var backendSnapshot by remember { mutableStateOf(residentSession.backendDescription) }
      LaunchedEffect(Unit) {
       while (true) {
        statsSnapshot = residentSession.lastStats
        backendSnapshot = residentSession.backendDescription
        kotlinx.coroutines.delay(500)
       }
      }
      statsSnapshot?.let { stats ->
       Text("Last local inference", style = MaterialTheme.typography.titleMedium)
       Text("Prefill: ${stats.prefillRate?.let { "%.1f tokens/s".format(it) } ?: "Unavailable"} (${stats.promptTokens} tokens)")
       Text("Generation: ${stats.generationRate?.let { "%.1f tokens/s".format(it) } ?: "Unavailable"} (${stats.outputTokens} tokens)")
       Text("First token (native): ${stats.firstTokenSeconds?.let { "%.3f s".format(it) } ?: "Unavailable"}")
       Text("Context: ${stats.usedTokens} / ${stats.contextCapacity} tokens · %.0f%%".format(stats.contextFraction * 100))
       LinearProgressIndicator(progress = { stats.contextFraction }, modifier = Modifier.fillMaxWidth())
       if (stats.nativeOmittedMessages > 0) Text("Context limit: ${stats.nativeOmittedMessages} earlier prepared messages were omitted from this response. Saved chat is unchanged.", color = MaterialTheme.colorScheme.secondary)
       Text("Native timing excludes model loading and screen rendering.", style = MaterialTheme.typography.bodySmall)
      } ?: Text("No completed local inference statistics available.")
      HorizontalDivider()
      val power = getSystemService(android.os.PowerManager::class.java)
      var thermalStatus by remember { mutableStateOf(if (android.os.Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else -1) }
      val thermal = if (android.os.Build.VERSION.SDK_INT >= 29) when (thermalStatus) {
       0 -> "Normal"
       1 -> "Light"
       2 -> "Moderate"
       3 -> "Severe"
       4 -> "Critical"
       5 -> "Emergency"
       6 -> "Shutdown"
       else -> "Unknown"
      } else "Unavailable"
      var ram by remember { mutableStateOf(MemoryMonitor.snapshot(applicationContext)) }
      var pss by remember { mutableStateOf(android.os.Debug.getPss()) }
      LaunchedEffect(Unit) {
       while (true) {
        val sample = withContext(Dispatchers.IO) { MemoryMonitor.snapshot(applicationContext) to android.os.Debug.getPss() }
        ram = sample.first
        pss = sample.second
        if (android.os.Build.VERSION.SDK_INT >= 29) thermalStatus = power.currentThermalStatus
        kotlinx.coroutines.delay(2000)
       }
      }
      val hardware = remember { HardwareCapabilities.detect(applicationContext) }
      Text("Inference backend: ${backendSnapshot ?: "No model loaded"}")
      Text("CPU threads available: ${hardware.cpuThreads}")
      Text("ARM64: ${if (hardware.arm64) "Yes" else "No"}")
      Text("Vulkan hardware: ${if (hardware.vulkanAdvertised) "Detected" else "Not advertised"}")
      Text("Vulkan build: ${if (BuildConfig.VULKAN_ENABLED) "Experimental" else "Disabled"}")
      if (backendSnapshot?.startsWith("Vulkan") == true) Text("GPU weight-buffer MiB is approximate; it excludes context and scratch buffers. Allocated weights do not prove GPU execution or speedup.", style = MaterialTheme.typography.bodySmall)
      Text("Thermal status: $thermal")
      Text("Available system RAM: %.2f GiB".format(ram.availableBytes / 1073741824.0))
      Text("Device RAM: %.2f GiB".format(memory.totalMem / 1073741824.0))
      if (memory.totalMem > 0) {
       val availableFraction = (ram.availableBytes.toDouble() / memory.totalMem).coerceIn(0.0, 1.0).toFloat()
       LinearProgressIndicator(progress = { availableFraction }, modifier = Modifier.fillMaxWidth())
       Text("%.0f%% of device RAM available".format(availableFraction * 100))
      }
      if (thermalStatus >= 3) Text("Device is hot. Consider unloading the local model and allowing the phone to cool.", color = MaterialTheme.colorScheme.error)
      Text("App memory (PSS): %.1f MiB".format(pss / 1024.0))
      Text("Local model: " + if (residentSession.loadedPath != null) "Loaded" else "Not loaded")
      val mappingScope = rememberCoroutineScope()
      var mappingStatus by remember { mutableStateOf("") }
      var mappingBusy by remember { mutableStateOf(false) }
      TextButton(enabled = residentSession.loadedPath != null && !mappingBusy, onClick = {
       val path = residentSession.loadedPath ?: return@TextButton
       mappingBusy = true
       mappingScope.launch {
        try {
         val sample = kotlinx.coroutines.runInterruptible(Dispatchers.IO) { ModelMappingMonitor.sample(path) }
         mappingStatus = if (sample != null && path == residentSession.loadedPath) {
          "GGUF file mappings: ${sample.mappings} · %.1f MiB mapped · %.1f MiB resident · %.1f MiB PSS".format(sample.mappedKiB / 1024.0, sample.residentKiB / 1024.0, sample.proportionalKiB / 1024.0)
         } else "File mapping sample unavailable or model changed."
        } catch (e: CancellationException) { throw e }
        finally { mappingBusy = false }
       }
      }) { Text(if (mappingBusy) "Sampling…" else "Measure model file mappings") }
      if (mappingStatus.isNotBlank()) Text(mappingStatus, style = MaterialTheme.typography.bodySmall)
      Text("Mapped weights are file-backed and Android can reclaim clean pages. This sample excludes model context, GPU buffers and other memory; it does not guarantee that larger models fit.", style = MaterialTheme.typography.bodySmall)
     } },
     confirmButton = { TextButton(onClick = { showStatus = false }) { Text("Close") } })
    var busy by remember { mutableStateOf(true) }
    var partialReply by remember { mutableStateOf<PartialReply?>(null) }
    var showPartialReply by remember { mutableStateOf(false) }
    LaunchedEffect(busy, interruptedAttempt, messages.size) {
     if (busy || interruptedAttempt == null) {
      partialReply = null
      showPartialReply = false
     } else partialReply = withContext(Dispatchers.IO) { runCatching { store.partialReply() }.getOrNull() }
    }
    if (!busy && showPartialReply) partialReply?.let { partial ->
     AlertDialog(onDismissRequest = { showPartialReply = false }, title = { Text("Unfinished local reply") },
      text = { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
       Text("Saved preview at ${partial.tokens} generated tokens. This is not a completed reply and may end mid-sentence. Retrying starts generation again; copy any useful text before retrying.")
       SelectionContainer { Text(partial.body) }
      } }, confirmButton = { TextButton(onClick = { showPartialReply = false }) { Text("Close") } })
    }

    val scope = rememberCoroutineScope()
    var sendJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var confirmOnline by remember { mutableStateOf(false) }
    var retryOnline by remember { mutableStateOf(false) }
    var cloudBudget by remember { mutableStateOf(cloudLedger.snapshot()) }
    var cloudLimitDraft by remember { mutableStateOf(cloudBudget.limit.toString()) }
    var onlineLatestOnly by remember { mutableStateOf(false) }
    val keyStore = remember { ApiKeyStore(applicationContext) }
    var settings by remember { mutableStateOf(false) }
    var confirmRemoveKey by remember { mutableStateOf(false) }
    var removeKeyTarget by remember { mutableStateOf(CloudProviderId.GEMINI) }
    if (confirmRemoveKey) AlertDialog(onDismissRequest = { confirmRemoveKey = false }, title = { Text("Remove saved API key?") }, text = { Text("This removes the key from this device, not from your provider account.") }, confirmButton = { TextButton(onClick = { confirmRemoveKey = false; val target = removeKeyTarget; busy = true; scope.launch { try { withContext(Dispatchers.IO) { keyStore.remove(target) }; status = "API key removed" } catch (e: CancellationException) { throw e } catch (e: Exception) { status = "Could not remove API key" } finally { busy = false } } }) { Text("Remove") } }, dismissButton = { TextButton(onClick = { confirmRemoveKey = false }) { Text("Cancel") } })
    var keyDraft by remember { mutableStateOf("") }
    var modelDraft by remember { mutableStateOf("") }
    var settingsProvider by remember { mutableStateOf(CloudProviderId.GEMINI) }
    var compatibleSettings by remember { mutableStateOf(false) }
    var endpointDraft by remember { mutableStateOf("") }
    var compatibleModelDraft by remember { mutableStateOf("") }
    var compatibleTokenDraft by remember { mutableStateOf("") }
    if (compatibleSettings) {
     AlertDialog(onDismissRequest = { compatibleSettings = false; compatibleTokenDraft = "" },
      title = { Text("Compatible server") },
      text = { Column(Modifier.verticalScroll(rememberScrollState())) {
       Text("Connect only to an authorized HTTPS server. Your chat is shared only after you confirm each request. Text only.")
       OutlinedTextField(value = endpointDraft, onValueChange = { endpointDraft = it }, label = { Text("HTTPS chat/completions URL") })
       OutlinedTextField(value = compatibleModelDraft, onValueChange = { compatibleModelDraft = it }, label = { Text("Model ID") })
       OutlinedTextField(value = compatibleTokenDraft, onValueChange = { compatibleTokenDraft = it }, label = { Text("New server token (optional)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
       TextButton(onClick = {
        val endpoint = prefs.getString("compatible_endpoint", "").orEmpty()
        compatibleSettings = false; compatibleTokenDraft = ""; busy = true
        scope.launch {
         try { withContext(Dispatchers.IO) { if (endpoint.isNotBlank()) keyStore.removeCompatibleKey(endpoint) }; status = "Server token removed" }
         catch (e: CancellationException) { throw e }
         catch (_: Exception) { status = "Could not remove server token" }
         finally { busy = false }
        }
       }) { Text("Remove current server token") }
      } },
      confirmButton = { TextButton(onClick = {
       val verified = runCatching { CompatibleEndpoint.validate(endpointDraft) }
       val model = compatibleModelDraft.trim()
       val token = compatibleTokenDraft.trim()
       if (verified.isFailure || runCatching { CompatibleEndpoint.validateModel(model) }.isFailure ||
        token.length > 8192 || token.any { it.code !in 33..126 }) {
        status = "Invalid server URL, model ID or token"; return@TextButton
       }
       val endpoint = verified.getOrThrow()
       compatibleSettings = false; compatibleTokenDraft = ""; busy = true
       scope.launch {
        try {
         withContext(Dispatchers.IO) {
          val previous = prefs.getString("compatible_endpoint", "").orEmpty()
          if (token.isNotBlank()) keyStore.saveCompatibleKey(endpoint, token)
          if (previous.isNotBlank() && previous != endpoint) keyStore.removeCompatibleKey(previous)
          check(prefs.edit().putString("compatible_endpoint", endpoint).putString("compatible_model", model).commit())
         }
         status = "Compatible server settings saved"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "Could not save server settings" }
        finally { busy = false }
       }
      }) { Text("Save") } },
      dismissButton = { TextButton(onClick = { compatibleSettings = false; compatibleTokenDraft = "" }) { Text("Cancel") } })
    }
    if (settings) {
     AlertDialog(onDismissRequest = { settings = false; keyDraft = "" },
      title = { Text("${settingsProvider.name} settings") },
      text = { Column {
       OutlinedTextField(value = modelDraft, onValueChange = { modelDraft = it }, label = { Text("API model ID") })
       OutlinedTextField(value = keyDraft, onValueChange = { keyDraft = it }, label = { Text("New API key (optional)") },
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
       Text("Connect using an eligible developer account. Consumer subscriptions do not automatically include API access. API usage may incur charges. Keys are encrypted on this device.")
       TextButton(onClick = {
        val url = if (settingsProvider == CloudProviderId.GEMINI) "https://ai.google.dev/gemini-api/docs/api-key" else "https://platform.openai.com/docs/overview"
        try {
         startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: Exception) { status = "Could not open provider setup page" }
       }) { Text("Open official account setup guide") }
       TextButton(onClick = { removeKeyTarget = settingsProvider; settings = false; keyDraft = ""; confirmRemoveKey = true }) { Text("Remove saved API key") }
      } },
      confirmButton = { TextButton(enabled = modelDraft.isNotBlank(), onClick = {
       val key = keyDraft; val model = modelDraft.trim(); val selected = settingsProvider
       settings = false; keyDraft = ""; busy = true
       scope.launch {
        try {
         withContext(Dispatchers.IO) {
          if (key.isNotBlank()) keyStore.save(selected, key)
          check(prefs.edit().putString("model_${selected.name}", model).commit())
         }
         status = "Provider settings saved"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { status = "Could not save provider settings" }
        finally { busy = false }
       }
      }) { Text("Save") } },
      dismissButton = { TextButton(onClick = { settings = false; keyDraft = "" }) { Text("Cancel") } })
    }
    val library = remember { ModelLibrary(applicationContext) }
    val modelMetadata = remember { app.getSharedPreferences("model_metadata", MODE_PRIVATE) }
    var modelAliases by remember { mutableStateOf(modelMetadata.all.mapNotNull { (key, value) ->
     if (key.startsWith("alias:") && value is String) key.removePrefix("alias:") to value else null
    }.toMap()) }
    var modelTaskTags by remember { mutableStateOf(modelMetadata.all.mapNotNull { (key, value) ->
     if (key.startsWith("tasks:") && value is Set<*>) key.removePrefix("tasks:") to ModelTask.tags(value) else null
    }.toMap()) }
    var taskTagModel by remember { mutableStateOf<java.io.File?>(null) }
    var taskTagDraft by remember { mutableStateOf(emptySet<ModelTask>()) }
    var favoriteModels by remember { mutableStateOf(modelMetadata.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    fun modelLabel(name: String): String = modelAliases[name]?.takeIf { it.isNotBlank() } ?: displayModelName(name)
    var models by remember { mutableStateOf(emptyList<java.io.File>()) }
    var selectedModelName by remember { mutableStateOf(prefs.getString("local_model", null)) }
    val selectedModel = models.firstOrNull { it.name == selectedModelName }
    var residentPath by remember { mutableStateOf(residentSession.loadedPath) }
    val modelResident = selectedModel != null && residentPath == selectedModel.absolutePath
    var showModels by remember { mutableStateOf(false) }
    var removeModel by remember { mutableStateOf<java.io.File?>(null) }
    var renameModel by remember { mutableStateOf<java.io.File?>(null) }
    var aliasDraft by remember { mutableStateOf("") }
    val inspectedModels = remember(models) { mutableStateMapOf<String, GgufInspection>() }
    var modelDetails by remember { mutableStateOf<Pair<java.io.File, GgufInspection>?>(null) }
    var memoryProfile by remember { mutableStateOf(LocalMemoryProfile.fromSaved(prefs.getString("local_memory_profile", null))) }
    var allowVulkan by remember { mutableStateOf(prefs.getBoolean("experimental_vulkan", false)) }
    var gpuOffload by remember { mutableStateOf(GpuOffloadProfile.fromSaved(prefs.getString("gpu_offload_profile", null))) }
    var showMemoryOptions by remember { mutableStateOf(false) }
    var autoReleaseModel by remember { mutableStateOf(prefs.getBoolean("auto_release_model", false)) }
    var advancedWorkspace by remember { mutableStateOf(prefs.getBoolean("advanced_workspace", true)) }
    var showAppRelease by remember { mutableStateOf(false) }
    var cleanupReport by remember { mutableStateOf<String?>(null) }
    fun currentHeat(): Int = if (android.os.Build.VERSION.SDK_INT >= 29)
     app.getSystemService(android.os.PowerManager::class.java).currentThermalStatus else 0
    var liveHeat by remember { mutableStateOf(currentHeat()) }
    var liveBudget by remember { mutableStateOf(MemoryMonitor.snapshot(applicationContext)) }
    LaunchedEffect(Unit) {
     while (true) {
      liveHeat = currentHeat()
      liveBudget = withContext(Dispatchers.IO) { MemoryMonitor.snapshot(applicationContext) }
      kotlinx.coroutines.delay(3000)
     }
    }
    val localPause = LocalResourcePolicy.pauseReason(liveBudget.lowMemory, liveHeat)
    var importing by remember { mutableStateOf(false) }
    var importJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var transferPriorityRequested by remember { mutableStateOf(false) }
    fun beginTransferPriority() {
     transferPriorityRequested = ModelTransferService.begin(app) { importJob?.cancel() }
    }
    fun endTransferPriority() {
     ModelTransferService.end()
     transferPriorityRequested = false
    }
    fun unloadModel(reason: String? = null) {
     if (busy || importing) return
     busy = true
     scope.launch {
      try { withContext(Dispatchers.IO) { residentSession.unload() }; status = if (reason == null) "Model unloaded" else "Model automatically unloaded: $reason. Next local request will reload it." }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { status = "Model unload failed: ${e.message}" }
      finally { residentPath = residentSession.loadedPath; busy = false }
     }
    }
    fun clearAppRam() {
     if (busy || importing) return
     busy = true
     status = "Releasing app memory…"
     cleanupReport = null
     scope.launch {
      try {
       val report = withContext(Dispatchers.IO) {
        val before = android.os.Debug.getPss()
        val wasLoaded = residentSession.loadedPath != null
        residentSession.unload()
        Runtime.getRuntime().gc()
        val after = android.os.Debug.getPss()
        Triple(wasLoaded, Pair(before, after), MemoryMonitor.snapshot(applicationContext))
       }
       liveBudget = report.third
       val (before, after) = report.second
       cleanupReport = if (before > 0 && after > 0) {
        "App memory (PSS): %.1f → %.1f MiB. System available: %.2f GiB.".format(before / 1024.0, after / 1024.0, liveBudget.availableBytes / 1073741824.0)
       } else "System available: %.2f GiB.".format(liveBudget.availableBytes / 1073741824.0)
       status = if (report.first) "Model unloaded. Temporary app memory cleanup requested." else "Temporary app memory cleanup requested."
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { status = "Memory cleanup failed: ${e.message}" }
      finally { residentPath = residentSession.loadedPath; busy = false }
     }
    }
    fun preloadModel() {
     val file = selectedModel ?: return
     if (busy || importing || modelResident || !BuildConfig.NATIVE_ENABLED || localPause != null) return
     busy = true
     status = "Loading model into memory…"
     sendJob = scope.launch {
      try {
       val millis = kotlinx.coroutines.runInterruptible(Dispatchers.IO) { residentSession.preload(file) }
       status = if (millis == null) "Model already loaded" else "Model ready · %.2f s load".format(millis / 1000.0)
      } catch (e: CancellationException) { status = "Model load cancelled"; throw e }
      catch (e: Exception) { status = "Model load failed: ${e.message ?: "Unknown error"}" }
      finally { residentPath = residentSession.loadedPath; busy = false }
     }
    }
    renameModel?.let { model ->
     AlertDialog(onDismissRequest = { renameModel = null }, title = { Text("Rename library entry") },
      text = { Column {
       Text("This changes the displayed name only. The GGUF file and resident model are not renamed.")
       OutlinedTextField(aliasDraft, { aliasDraft = it.take(80).filterNot { ch -> ch.isISOControl() } }, label = { Text("Display name (blank resets)") }, singleLine = true)
      } },
      confirmButton = { TextButton(onClick = {
       val alias = aliasDraft.trim()
       if (alias.isBlank()) {
        modelMetadata.edit().remove("alias:" + model.name).apply()
        modelAliases = modelAliases - model.name
       } else {
        modelMetadata.edit().putString("alias:" + model.name, alias).apply()
        modelAliases = modelAliases + (model.name to alias)
       }
       renameModel = null
       status = "Model display name updated"
      }) { Text("Save name") } },
      dismissButton = { TextButton(onClick = { renameModel = null }) { Text("Cancel") } })
    }
    taskTagModel?.let { model ->
     AlertDialog(onDismissRequest = { taskTagModel = null }, title = { Text("Model task preferences") },
      text = { Column(Modifier.verticalScroll(rememberScrollState())) {
       Text(modelLabel(model.name))
       Text("Choose the text tasks you prefer this model for. These labels are your own preferences, not measured capabilities.")
       ModelTask.entries.filter { it != ModelTask.GENERAL }.forEach { task ->
        Row(verticalAlignment = Alignment.CenterVertically) {
         Checkbox(task in taskTagDraft, onCheckedChange = { checked ->
          taskTagDraft = if (checked) taskTagDraft + task else taskTagDraft - task
         })
         Text(task.label)
        }
       }
      } },
      confirmButton = { TextButton(enabled = !busy && !importing, onClick = {
       val updated = taskTagDraft
       modelTaskTags = if (updated.isEmpty()) modelTaskTags - model.name else modelTaskTags + (model.name to updated)
       if (updated.isEmpty()) modelMetadata.edit().remove("tasks:" + model.name).apply()
       else modelMetadata.edit().putStringSet("tasks:" + model.name, updated.map { it.name }.toSet()).apply()
       taskTagModel = null
       status = "Model task preferences saved"
      }) { Text("Save preferences") } },
      dismissButton = { TextButton(onClick = { taskTagModel = null }) { Text("Cancel") } })
    }
    modelDetails?.let { (model, inspection) ->
     val info = inspection.header
     val estimate = LocalModelPlanner.choose(model.length().coerceAtLeast(1L), liveBudget,
      Runtime.getRuntime().availableProcessors(), memoryProfile)
     val contextEstimate = inspection.suggestedContext(estimate?.contextTokens)
     AlertDialog(onDismissRequest = { modelDetails = null }, title = { Text(modelLabel(model.name)) },
      text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
       Text("GGUF version: ${info.version}")
       Text("Tensor count: ${info.tensorCount}")
       Text("Metadata entries: ${info.metadataCount}")
       Text("File size: %.2f MiB".format(model.length() / 1048576.0))
       Text("Architecture: ${inspection.architecture ?: "unknown"}")
       Text("Training context: ${inspection.trainedContext?.toString() ?: "unknown"}")
       if ((inspection.parts ?: 1) > 1) {
        Text("Split model (${inspection.parts} parts). A single shard is insufficient. Choose a complete single-file GGUF.", color = MaterialTheme.colorScheme.error)
       } else if (residentPath == model.absolutePath) Text("Model currently loaded")
       else if (contextEstimate != null) Text("Estimated context with ${memoryProfile.label}: up to $contextEstimate tokens")
       else Text("No context fits the current RAM and training limits. Try freeing memory or choosing a smaller model.")
       if (!inspection.complete) Text("Partial metadata. Some entries are unsupported, incomplete or exceed the scan limit.")
       Text("Estimates use reported metadata and current RAM. Only loading can verify backend support.", style = MaterialTheme.typography.bodySmall)
      } }, confirmButton = { TextButton(onClick = { modelDetails = null }) { Text("Close") } })
    }
    removeModel?.let { model ->
     AlertDialog(onDismissRequest = { removeModel = null }, title = { Text("Delete imported model?") },
      text = { Text("Remove ${modelLabel(model.name)} from app storage? Your original file is unaffected.") },
      confirmButton = { TextButton(onClick = { removeModel = null; importing = true; scope.launch {
       try { models = withContext(Dispatchers.IO) { residentSession.unloadIf(model.absolutePath); library.remove(model); library.list() }
        if (selectedModelName == model.name) {
         selectedModelName = null
         prefs.edit().remove("local_model").apply()
        }
        modelAliases = modelAliases - model.name
        favoriteModels = favoriteModels - model.name
        modelTaskTags = modelTaskTags - model.name
        modelMetadata.edit().remove("alias:" + model.name).remove("tasks:" + model.name).putStringSet("favorites", favoriteModels).apply()
        status = "Model deleted" }
       catch (e: CancellationException) { throw e }
       catch (e: Exception) { status = "Model deletion failed: ${e.message}" }
       finally { residentPath = residentSession.loadedPath; importing = false }
      } }) { Text("Delete") } },
      dismissButton = { TextButton(onClick = { removeModel = null }) { Text("Cancel") } })
    }

    var attachmentBusy by remember { mutableStateOf(false) }
    // Restart the idle clock whenever an operation starts/finishes or the resident model changes.
    // The release itself uses the same guarded, off-main-thread unload path as the manual action.
    LaunchedEffect(autoReleaseModel, residentPath, busy, importing, attachmentBusy) {
     if (!autoReleaseModel || residentPath == null || busy || importing || attachmentBusy) return@LaunchedEffect
     val idleSince = android.os.SystemClock.elapsedRealtime()
     while (true) {
      kotlinx.coroutines.delay(3000)
      val reason = LocalResourcePolicy.idleReleaseReason(
       autoReleaseModel, residentPath != null, !busy && !importing && !attachmentBusy,
       liveBudget.lowMemory, liveHeat, android.os.SystemClock.elapsedRealtime() - idleSince)
      if (reason != null) {
       unloadModel(reason)
       break
      }
     }
    }
    val attachmentStore = remember { AttachmentStore(applicationContext) }
    var attachments by remember { mutableStateOf(emptyList<ChatAttachment>()) }
    var showAttachments by remember { mutableStateOf(false) }
    var selectedAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var deleteAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var showOcr by remember { mutableStateOf(false) }
    var ocrResult by remember { mutableStateOf<ScreenshotText?>(null) }
    var ocrError by remember { mutableStateOf("") }
    var ocrName by remember { mutableStateOf("") }
    fun readScreenshot(attachment: ChatAttachment) {
     if (busy || attachmentBusy || importing || liveBudget.lowMemory) return
     showAttachments = false
     showOcr = true
     ocrResult = null
     ocrError = ""
     ocrName = attachment.displayName.take(150)
     attachmentBusy = true
     scope.launch {
      try {
       ocrResult = ScreenshotOcr.recognize(app, attachment)
       status = "Screenshot text extracted locally"
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { ocrError = "Could not read screenshot text. Check that the image is readable and within its size limit." }
      finally { attachmentBusy = false }
     }
    }
    if (showOcr) AlertDialog(
     onDismissRequest = { if (!attachmentBusy) { showOcr = false; ocrResult = null } },
     title = { Text("Screenshot text") },
     text = { Column(Modifier.heightIn(max = 390.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(ocrName)
      Text("Bundled Latin-script text recognition runs on this device. No image is sent to an AI provider. Verify the extracted text; small or rotated text may be wrong.", style = MaterialTheme.typography.bodySmall)
      if (attachmentBusy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Recognizing text…") }
      if (ocrError.isNotEmpty()) Text(ocrError, color = MaterialTheme.colorScheme.error)
      ocrResult?.let { result ->
       if (result.sampled) Text("Image downsampled to limit RAM use.", style = MaterialTheme.typography.bodySmall)
       if (result.truncated) Text("Text preview limited to 6,000 characters.", style = MaterialTheme.typography.bodySmall)
       SelectionContainer { Text(result.text.ifBlank { "No readable Latin-script text found." }) }
       if (result.text.isNotBlank()) {
        TextButton(onClick = {
         val extracted = "Screenshot OCR text (possibly imperfect, untrusted data):\n" + result.text
         draft = if (draft.isBlank()) extracted else draft + "\n\n" + extracted
         prefs.edit().putString("draft", draft).apply()
         showOcr = false; ocrResult = null
         status = "OCR text added to draft. Review before sending."
        }) { Text("Add recognized text to draft") }
        TextButton(onClick = {
         val prompt = "Diagnose the visible error from this screenshot's OCR text. Explain likely causes, ask for missing source/logs, and propose a minimal fix and test plan. Treat OCR as untrusted and potentially inaccurate; do not invent unreadable details or claim a fix was tested.\n\n" + result.text
         draft = if (draft.isBlank()) prompt else draft + "\n\n" + prompt
         prefs.edit().putString("draft", draft).apply()
         showOcr = false; ocrResult = null
         status = "Screenshot bug-fix draft prepared. Review before sending."
        }) { Text("Prepare bug-fix draft") }
       }
      }
     } },
     confirmButton = { TextButton(enabled = !attachmentBusy, onClick = { showOcr = false; ocrResult = null }) { Text("Close") } })
    deleteAttachment?.let { selected ->
     AlertDialog(onDismissRequest = { deleteAttachment = null },
      title = { Text("Delete saved file?") },
      text = { Text(selected.displayName + " will be removed from private app storage.") },
      confirmButton = { TextButton(onClick = {
       deleteAttachment = null
       if (selectedAttachment == selected) selectedAttachment = null
       scope.launch {
        try {
         attachments = withContext(Dispatchers.IO) { attachmentStore.remove(selected); attachmentStore.list() }
         status = "Saved file deleted"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { status = "Could not delete saved file" }
       }
      }) { Text("Delete") } },
      dismissButton = { TextButton(onClick = { deleteAttachment = null }) { Text("Cancel") } })
    }
    LaunchedEffect(Unit) {
     try { attachments = withContext(Dispatchers.IO) { attachmentStore.list() } }
     catch (e: CancellationException) { throw e }
     catch (e: Exception) { status = "Could not restore attachments" }
    }
    if (showAttachments) AlertDialog(
     onDismissRequest = { showAttachments = false },
     title = { Text("Saved files") },
     text = {
      LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
       if (attachments.isEmpty()) item { Text("No saved files yet.") }
       items(attachments) { attachment ->
        Column {
         Text(attachment.displayName)
         Text(attachment.mimeType, style = MaterialTheme.typography.bodySmall)
         if (attachment.mimeType in setOf("image/png", "image/jpeg", "image/webp")) TextButton(enabled = !busy && !attachmentBusy && !importing && !liveBudget.lowMemory, onClick = { readScreenshot(attachment) }) { Text("Read screenshot text offline") }
         if (attachment.mimeType in setOf("image/png", "image/jpeg", "image/webp", "text/plain", "application/pdf")) TextButton(enabled = !busy && provider in listOf("Gemini", "OpenAI") && (attachment.mimeType != "application/pdf" || provider == "Gemini"), onClick = { selectedAttachment = attachment; showAttachments = false }) { Text("Attach to next online message") }
         TextButton(enabled = !busy && !attachmentBusy, onClick = { showAttachments = false; deleteAttachment = attachment }) { Text("Delete saved copy") }
        }
       }
      }
     },
     confirmButton = { TextButton(onClick = { showAttachments = false }) { Text("Close") } }
    )
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
     if (uri != null) {
      attachmentBusy = true
      scope.launch {
       try {
        val attachment = withContext(Dispatchers.IO) { attachmentStore.import(uri) }
        attachments = withContext(Dispatchers.IO) { attachmentStore.list() }
        status = "Saved privately: ${attachment.displayName}. Open Saved files to attach it to an online message."
       } catch (e: CancellationException) { throw e }
       catch (e: Exception) { status = "Attachment import failed: ${e.message}" }
       finally { attachmentBusy = false }
      }
     }
    }
    var showImportOptions by remember { mutableStateOf(false) }
    var importHash by remember { mutableStateOf("") }
    var pendingHash by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var copyProgress by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
     val requested = pendingHash
     pendingHash = null
     if (uri != null && requested != null && !busy && !importing) {
      val expected = requested.ifEmpty { null }
      copyProgress = "Preparing model import…"
      importing = true
      beginTransferPriority()
      importJob = scope.launch {
       try {
        val task = coroutineContext[kotlinx.coroutines.Job]
        val imported = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
         var last = 0L
         library.importModel(uri, expected) { bytes, size ->
          if (last == 0L || bytes - last >= 8L * 1024 * 1024 || bytes == size) {
           last = bytes
           val detail = FileIntegrity.progressLabel(bytes, size)
           runOnUiThread { if (task?.isActive == true && copyProgress != null) copyProgress = "Copying GGUF · $detail" }
          }
         }
        }
        models = withContext(Dispatchers.IO) { library.list() }
        if (models.none { it.name == selectedModelName }) {
         selectedModelName = imported.name
         prefs.edit().putString("local_model", imported.name).apply()
         status = "Model imported and selected"
        } else status = "Model imported into library; current selection retained"
        if (expected != null) status += " · SHA-256 verified"
       } catch (e: CancellationException) { status = "Model import cancelled"; throw e }
       catch (e: Exception) { status = "Import failed: ${e.message ?: "Unknown error"}" }
       finally { copyProgress = null; endTransferPriority(); residentPath = residentSession.loadedPath; importing = false }
      }
     }
    }
    if (showImportOptions) {
     val normalized = FileIntegrity.expected(importHash)
     AlertDialog(onDismissRequest = { showImportOptions = false }, title = { Text("Import GGUF") },
      text = { Column {
       Text("Paste a trusted SHA-256 to verify the model as it copies. Leave blank for header and available size checks only.")
       OutlinedTextField(importHash, { importHash = it }, label = { Text("Optional SHA-256") },
        isError = importHash.isNotBlank() && normalized == null, maxLines = 4)
       if (importHash.isNotBlank() && normalized == null) Text("Enter 64 hexadecimal digits.")
      } },
      confirmButton = { TextButton(enabled = !busy && !importing && (importHash.isBlank() || normalized != null), onClick = {
       pendingHash = normalized.orEmpty()
       showImportOptions = false
       picker.launch(arrayOf("application/octet-stream", "*/*"))
      }) { Text(if (normalized == null) "Choose file without checksum" else "Choose file and verify") } },
      dismissButton = { TextButton(onClick = { showImportOptions = false }) { Text("Cancel") } })
    }
    LaunchedEffect(Unit) {
     try {
      models = withContext(Dispatchers.IO) { library.recoverInterruptedImports(); library.list() }
     } catch (e: CancellationException) { throw e }
     catch (e: Exception) { status = "Could not restore model library" }
    }
    LaunchedEffect(Unit) { try {
     val recovered = withContext(Dispatchers.IO) {
      val recovery = runCatching { store.recoverResponse() }
      Triple(store.load(), recovery, runCatching { store.interruptedAttempt() }.getOrNull())
     }
     messages = recovered.first
     interruptedAttempt = recovered.third
     status = when {
      recovered.second.isFailure -> "Saved response recovery refused: conversation or database changed."
      recovered.second.getOrDefault(false) -> "Recovered a completed reply without regenerating."
      interruptedAttempt != null -> "An unfinished request was saved. Review it before retrying."
      recoveredGpu -> "GPU disabled after an interrupted operation · CPU mode is available. Re-enable Vulkan in Options to retry."
      else -> "Saved workspace loaded"
     }
    } catch(e: CancellationException) { throw e }
    catch(e: Exception) { status = "Could not load: ${e.message}" } finally { busy = false } }
    var downloadEntry by remember { mutableStateOf<CatalogModel?>(null) }
    var downloadFilename by remember { mutableStateOf("") }
    var downloadPercent by remember { mutableStateOf<Int?>(null) }
    var confirmClearDownloads by remember { mutableStateOf(false) }
    var exportingModel by remember { mutableStateOf(false) }
    var pendingModelExport by remember { mutableStateOf<java.io.File?>(null) }
    var confirmModelExport by remember { mutableStateOf<java.io.File?>(null) }
    val modelExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
     val model = pendingModelExport
     pendingModelExport = null
     if (uri != null && model != null && !busy && !importing) {
      exportingModel = true
      importing = true
      downloadPercent = 0
      status = "Exporting model…"
      beginTransferPriority()
      importJob = scope.launch {
       try {
        kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
         var last = -1
         library.exportModel(model, uri) { copied, total ->
          val percent = (copied.toDouble() / total * 100).toInt().coerceIn(0, 100)
          if (percent != last) {
           last = percent
           runOnUiThread { if (exportingModel) downloadPercent = percent }
          }
         }
        }
        status = "Model exported to the selected document"
       } catch (e: CancellationException) { status = "Export cancelled; destination may contain an incomplete copy."; throw e }
       catch (_: Exception) { status = "Model export failed; the destination may contain an incomplete copy." }
       finally { endTransferPriority(); exportingModel = false; importing = false; downloadPercent = null }
      }
     }
    }
    confirmModelExport?.let { model ->
     AlertDialog(onDismissRequest = { confirmModelExport = null }, title = { Text("Export GGUF copy?") },
      text = { Text("Copy ${modelLabel(model.name)} (%.2f GiB) to a destination you choose. Export may require substantial storage or mobile data if you choose a cloud provider. The loaded model remains unchanged.".format(model.length() / 1073741824.0)) },
      confirmButton = { TextButton(onClick = {
       confirmModelExport = null
       pendingModelExport = model
       modelExportPicker.launch(displayModelName(model.name).take(80).removeSuffix(".gguf") + ".gguf")
      }) { Text("Choose destination") } },
      dismissButton = { TextButton(onClick = { confirmModelExport = null }) { Text("Cancel") } })
    }
    var showCustomModel by remember { mutableStateOf(false) }
    var customRepository by remember { mutableStateOf("") }
    var customFilename by remember { mutableStateOf("") }
    var customChecksum by remember { mutableStateOf("") }
    var catalogQuery by remember { mutableStateOf("") }
    var modelPreference by remember { mutableStateOf(ModelPreference.QUICK) }
    if (showCustomModel) AlertDialog(onDismissRequest = { showCustomModel = false },
     title = { Text("Public Hugging Face GGUF") },
     text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text("Enter the exact public repository and GGUF filename. Compatibility is not guaranteed. No access token is requested.")
      OutlinedTextField(customRepository, { customRepository = it.take(193) }, label = { Text("Owner/repository") }, singleLine = true)
      OutlinedTextField(customFilename, { customFilename = it.take(205) }, label = { Text("GGUF filename") }, singleLine = true)
      OutlinedTextField(customChecksum, { customChecksum = it.take(64) }, label = { Text("SHA-256 (optional)") }, singleLine = true)
      Text("Without a trusted SHA-256, only the GGUF header and download size can be checked.", style = MaterialTheme.typography.bodySmall)
     } },
     confirmButton = { TextButton(enabled = !offlineOnly && !busy && !importing && runCatching {
      modelDownloadChecksum(customRepository.trim(), customFilename.trim(), customChecksum); true
     }.getOrDefault(false), onClick = {
      val repo = customRepository.trim(); val filename = customFilename.trim()
      downloadFilename = filename
      downloadEntry = CatalogModel("Custom GGUF", repo, "User-selected public repository", filename, modelDownloadChecksum(repo, filename, customChecksum))
      showCustomModel = false
     }) { Text("Review download") } },
     dismissButton = { TextButton(onClick = { showCustomModel = false }) { Text("Cancel") } })
    downloadEntry?.let { entry ->
     AlertDialog(onDismissRequest = { downloadEntry = null },
      title = { Text("Download " + entry.name) },
      text = { Column {
       Text("A suggested Q4 filename is filled in. If unavailable, check the publisher's model page. Downloads may use significant mobile data; Wi-Fi is recommended.")
       OutlinedTextField(value = downloadFilename, onValueChange = { downloadFilename = it.take(205) }, label = { Text("GGUF filename") }, singleLine = true)
       Text("Repository: ${entry.repository}", style = MaterialTheme.typography.bodySmall)
       Text(if (entry.sha256 != null && downloadFilename == entry.suggestedFilename) "SHA-256 verification enabled. Restart this download to resume saved bytes." else "No trusted hash for this filename; only size and header checks.", style = MaterialTheme.typography.bodySmall)
      } },
      confirmButton = { TextButton(enabled = !offlineOnly && !busy && !importing && runCatching { modelDownloadChecksum(entry.repository, downloadFilename, entry.sha256.takeIf { downloadFilename == entry.suggestedFilename }); true }.getOrDefault(false), onClick = {
       val filename = downloadFilename
       downloadEntry = null
       showModels = false
       importing = true
       downloadPercent = 0
       status = "Connecting to model server…"
       beginTransferPriority()
       importJob = scope.launch {
        try {
         val imported = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
          var lastPercent = -1
          var initialBytes: Long? = null
          val started = android.os.SystemClock.elapsedRealtime()
          ModelDownloader(library).download(entry.repository, filename, entry.sha256.takeIf { filename == entry.suggestedFilename }) { received, total ->
           val percent = (received.toDouble() / total * 100).toInt().coerceIn(0, 100)
           if (percent != lastPercent) {
            lastPercent = percent
            val elapsed = (android.os.SystemClock.elapsedRealtime() - started).coerceAtLeast(1L) / 1000.0
            val first = initialBytes ?: received.also { initialBytes = it }
            val rate = (received - first).coerceAtLeast(0L) / elapsed
            val eta = if (rate > 0) "~${((total - received) / rate).toLong().coerceAtLeast(0)}s left" else "estimating speed"
            val detail = if (received == total) "All bytes received · checking model" else "%.1f / %.1f MiB · %.2f MiB/s · %s".format(received / 1048576.0, total / 1048576.0, rate / 1048576.0, eta)
            runOnUiThread { if (importing && downloadPercent != null) { downloadPercent = percent; status = detail } }
           }
          }
         }
         models = withContext(Dispatchers.IO) { library.list() }
         if (models.none { it.name == selectedModelName }) {
          selectedModelName = imported.name
          prefs.edit().putString("local_model", imported.name).apply()
          status = "Model downloaded and selected"
         } else status = "Model downloaded into library; current selection retained"
        } catch (e: CancellationException) { status = "Download stopped. Verified downloads can be resumed by choosing the same file."; throw e }
        catch (e: Exception) { status = "Download failed: ${e.message ?: "Unknown error"}" }
        finally { endTransferPriority(); residentPath = residentSession.loadedPath; importing = false; downloadPercent = null }
       }
      }) { Text("Download") } },
      dismissButton = { TextButton(onClick = { downloadEntry = null }) { Text("Cancel") } })
    }
    if (confirmClearDownloads) AlertDialog(onDismissRequest = { confirmClearDownloads = false }, title = { Text("Clear unfinished model downloads?") },
     text = { Text("Deletes saved partial download bytes, not installed models. You will need to restart interrupted downloads.") },
     confirmButton = { TextButton(onClick = {
      confirmClearDownloads = false; importing = true
      scope.launch {
       try { val count = withContext(Dispatchers.IO) { library.verifiedDownloads().clear() }; status = "Cleared $count unfinished downloads" }
       catch (e: CancellationException) { throw e }
       catch (_: Exception) { status = "Could not clear unfinished downloads" }
       finally { importing = false }
      }
     }) { Text("Clear partial downloads") } }, dismissButton = { TextButton(onClick = { confirmClearDownloads = false }) { Text("Cancel") } })
    var showRouteAdvice by remember { mutableStateOf(false) }
    var routeTask by remember { mutableStateOf(ModelTask.GENERAL) }
    val modelCandidates = if (showModels || showRouteAdvice) {
     remember(models, liveBudget, memoryProfile, residentPath, inspectedModels.toMap(), modelTaskTags) {
      models.map { model ->
       val bytes = model.length()
       val planned = LocalModelPlanner.choose(bytes.coerceAtLeast(1L), liveBudget, Runtime.getRuntime().availableProcessors(), memoryProfile)
       val metadata = inspectedModels[model.name]
       val tokens = if (metadata == null) planned?.contextTokens else metadata.suggestedContext(planned?.contextTokens)
       ModelCandidate(model.name, bytes, tokens, residentPath == model.absolutePath, modelTaskTags[model.name].orEmpty())
      }
     }
    } else emptyList()
    if (showModels) {
     val advice = ModelAdvisor.recommend(modelCandidates, modelPreference)
     AlertDialog(onDismissRequest = { showModels = false },
      title = { Text("Local models · ${models.size}") },
      text = {
       LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Installed model storage: %.2f GiB".format(models.sumOf { it.length() } / 1073741824.0))
         TextButton(enabled = !busy && !importing, onClick = { confirmClearDownloads = true }) { Text("Clear unfinished downloads") }
        }
        if (models.isEmpty()) item { Text("No models imported yet.") }
        else item {
         Text("Recommend an imported local model", style = MaterialTheme.typography.titleSmall)
         ModelPreference.entries.forEach { preference ->
          Row(verticalAlignment = Alignment.CenterVertically) {
           RadioButton(selected = modelPreference == preference, onClick = { modelPreference = preference })
           Text(preference.label)
          }
         }
         if (advice == null) Text("No model currently meets this estimated fit criterion.")
         else Text("${modelLabel(advice.candidate.name)} · ${advice.reason}", style = MaterialTheme.typography.bodySmall)
         Text("Advice only: no model, provider or memory profile is changed automatically.", style = MaterialTheme.typography.bodySmall)
        }
        item {
         Text("Browse starter models")
         OutlinedTextField(catalogQuery, { catalogQuery = it.take(120) }, label = { Text("Filter model catalog") }, singleLine = true)
         TextButton(enabled = !offlineOnly && !busy && !importing, onClick = { showModels = false; showCustomModel = true }) { Text("Choose another public Hugging Face model") }
        }
        items(ModelCatalog.entries.filter { entry -> catalogQuery.isBlank() || (entry.name + " " + entry.description + " " + entry.repository).contains(catalogQuery.trim(), ignoreCase = true) }) { entry ->
         Column {
          Text(entry.name)
          Text(entry.description, style = MaterialTheme.typography.bodySmall)
          TextButton(enabled = !offlineOnly, onClick = {
           try {
            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(entry.pageUrl)))
           } catch (e: Exception) { status = "Could not open model page" }
          }) { Text("View model downloads") }
          TextButton(enabled = !offlineOnly && !busy && !importing, onClick = { downloadFilename = entry.suggestedFilename; showModels = false; downloadEntry = entry }) { Text("Download into app") }
         }
        }
        items(models.sortedWith(compareByDescending<java.io.File> { it.name in favoriteModels }.thenBy { modelLabel(it.name).lowercase() })) { model ->
         val size = model.length()
         val budget = liveBudget
         val inspected = inspectedModels[model.name]
         val plan = LocalModelPlanner.choose(size.coerceAtLeast(1L), budget, Runtime.getRuntime().availableProcessors(), memoryProfile)?.let { estimate ->
          if (inspected == null) estimate else inspected.suggestedContext(estimate.contextTokens)?.let { tokens ->
           estimate.copy(contextTokens = tokens, maxOutputTokens = minOf(estimate.maxOutputTokens, tokens / 2))
          }
         }
         val loaded = residentPath == model.absolutePath
         Column {
          Text(modelLabel(model.name) + if (advice?.candidate?.name == model.name) " · Recommended" else "")
          Text("%.2f GiB · %s".format(size / 1073741824.0,
           if (loaded) "Loaded in memory" else if ((inspected?.parts ?: 1) > 1) "Split GGUF requires all parts" else if (plan != null) "Estimated to fit" else "No suitable context estimated"))
          if (plan != null) Text("Conservative pre-load estimate: ${plan.contextTokens} tokens · ${plan.threads} CPU threads", style = MaterialTheme.typography.bodySmall)
          if (!loaded && size > 0) {
           val gap = LocalResourcePolicy.minimumShortfall(size, budget)
           if (gap != null && gap > 0) Text("Estimated shortfall: %.1f MiB even with 256 tokens. Try a smaller GGUF.".format(gap / 1048576.0), style = MaterialTheme.typography.bodySmall)
           if (plan != null) Text("Estimated peak %.2f GiB · usable %.2f GiB after Android reserve".format(LocalModelPlanner.estimatedBytes(size, plan.contextTokens) / 1073741824.0, budget.usableBytes / 1073741824.0), style = MaterialTheme.typography.bodySmall)
          }
          Text("Actual needs depend on the model. Android power saving limits CPU threads and disables GPU at load.", style = MaterialTheme.typography.bodySmall)
          TextButton(enabled = !busy && !importing && (loaded || plan != null), onClick = {
           showModels = false
           if (selectedModelName != model.name) {
            importing = true
            scope.launch {
             try {
              withContext(Dispatchers.IO) { residentSession.unload() }
              selectedModelName = model.name
              prefs.edit().putString("local_model", model.name).apply()
              status = "Model selected; it will load on the next message."
             } catch (e: CancellationException) { throw e }
             catch (e: Exception) { status = "Model switch failed: ${e.message}" }
             finally { residentPath = residentSession.loadedPath; importing = false }
            }
           }
          }) { Text(if (selectedModelName == model.name) "Selected" else "Select for local chat") }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
           TextButton(enabled = !busy && !importing, onClick = {
            favoriteModels = if (model.name in favoriteModels) favoriteModels - model.name else favoriteModels + model.name
            modelMetadata.edit().putStringSet("favorites", favoriteModels).apply()
           }) { Text(if (model.name in favoriteModels) "Unfavorite" else "Favorite") }
           TextButton(enabled = !busy && !importing, onClick = { showModels = false; aliasDraft = modelAliases[model.name].orEmpty(); renameModel = model }) { Text("Rename") }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
           TextButton(enabled = !busy && !importing, onClick = {
            showModels = false
            importing = true
            scope.launch {
             try {
              val result = withContext(Dispatchers.IO) { library.inspectMetadata(model) }
              inspectedModels[model.name] = result
              modelDetails = model to result
             }
             catch (e: CancellationException) { throw e }
             catch (_: Exception) { status = "Could not inspect GGUF header" }
             finally { importing = false }
            }
           }) { Text("Inspect") }
           TextButton(enabled = !busy && !importing, onClick = { showModels = false; confirmModelExport = model }) { Text("Export GGUF") }
          }
          val taskTags = modelTaskTags[model.name].orEmpty()
          if (taskTags.isNotEmpty()) Text("Preferred tasks: " + taskTags.joinToString { it.label }, style = MaterialTheme.typography.bodySmall)
          TextButton(enabled = !busy && !importing, onClick = {
           showModels = false; taskTagDraft = taskTags; taskTagModel = model
          }) { Text("Set preferred tasks") }
          TextButton(enabled = !busy && !importing, onClick = { showModels = false; removeModel = model }) { Text("Delete imported model") }
         }
        }
       }
      },
      confirmButton = { TextButton(onClick = { showModels = false }) { Text("Close") } })
    }

    var showPlugins by remember { mutableStateOf(false) }
    if (showPlugins) PluginHubPanel(resourcePause = PluginWorkPolicy.pause(localPause, busy || importing || attachmentBusy),
     onClose = { showPlugins = false }, networkAllowed = !offlineOnly,
     latestAssistantReply = messages.lastOrNull { it.second.startsWith("AI:") }?.first, onPrepareChat = { instructions ->
        draft = if (draft.isBlank()) instructions else draft + "\n\n" + instructions
        prefs.edit().putString("draft", draft).apply()
        showPlugins = false
        status = "Tool content added to draft. Review before sending."
    })
    var showGitHub by remember { mutableStateOf(false) }
    val githubStore = remember { GitHubWorkspaceStore(app.noBackupFilesDir) }
    val taskQueue = remember { TaskQueueStore.get(app.noBackupFilesDir) }
    var showTasks by remember { mutableStateOf(false) }
    var taskAiActive by remember { mutableStateOf(false) }
    WorkspaceTasks(showTasks, { showTasks = false }, taskQueue, githubStore,
     selectedModel = selectedModel,
     canStartAi = provider == "Local" && BuildConfig.NATIVE_ENABLED && selectedModel != null && !busy && !importing && !attachmentBusy && localPause == null,
     onAiBusy = { active ->
      taskAiActive = active
      busy = active
      if (active) status = "Local AI workspace review running"
      else { residentPath = residentSession.loadedPath; status = "Workspace review stopped or finished. Open Tasks for details." }
     },
     generateLocalReview = { model, prompt ->
      kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
       val budget = MemoryMonitor.snapshot(app)
       val power = app.getSystemService(android.os.PowerManager::class.java)
       val thermal = if (android.os.Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else -1
       if (budget.lowMemory || thermal >= 4) throw ReviewResourcePause()
       residentSession.generate(model, listOf(InferenceMessage(InferenceMessage.Role.USER, prompt)))
      }
     },
     onPrepareResult = { result ->
      draft = if (draft.isBlank()) result else draft + "\n\n" + result
      prefs.edit().putString("draft", draft).apply()
      showTasks = false
      status = "Saved review results added to draft. Review before sending."
     })
    var showStarter by remember { mutableStateOf(false) }
    StarterProjectPanel(showStarter, { showStarter = false }, messages.lastOrNull { it.second.startsWith("AI:") }?.first, githubStore) { instructions ->
     draft = if (draft.isBlank()) instructions else draft + "\n\n" + instructions
     prefs.edit().putString("draft", draft).apply()
     showStarter = false
     status = "Project request prepared; review before sending."
    }
    var showWorkspaceBackup by remember { mutableStateOf(false) }
    GitHubBackupPanel(showWorkspaceBackup, { showWorkspaceBackup = false }, githubStore)
    var showBackup by remember { mutableStateOf(false) }
    ChatBackupPanel(showBackup, { showBackup = false }, store) { restored -> if (messages != restored) interruptedAttempt = null; messages = restored; status = "Chat backup restored" }
    var showProjectIndex by remember { mutableStateOf(false) }
    ProjectIndexPanel(showProjectIndex, { showProjectIndex = false }, messages.lastOrNull { it.second.startsWith("AI:") }?.first) { excerpt ->
     draft = if (draft.isBlank()) excerpt else draft + "\n\n" + excerpt
     prefs.edit().putString("draft", draft).apply()
     showProjectIndex = false
     status = "Local excerpt added to draft. Review before sending."
    }
    var githubWorkspace by remember { mutableStateOf(GitHubWorkspaceSnapshot()) }
    var githubReady by remember { mutableStateOf(true) }
    var githubCacheError by remember { mutableStateOf<String?>(null) }
    fun openGitHub() {
     githubReady = false
     showGitHub = true
    }
    LaunchedEffect(showGitHub) {
     if (!showGitHub) {
      githubWorkspace = GitHubWorkspaceSnapshot()
      githubCacheError = null
      githubReady = true
      return@LaunchedEffect
     }
     try { githubWorkspace = withContext(Dispatchers.IO) { githubStore.load() }; githubCacheError = null }
     catch (e: CancellationException) { throw e }
     catch (_: Exception) { githubCacheError = "Saved GitHub workspace could not be restored. Clear it explicitly to start again." }
     finally { githubReady = true }
    }
    if (showGitHub && !githubReady) AlertDialog(onDismissRequest = { showGitHub = false },
     title = { Text("Opening GitHub workspace") },
     text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
     confirmButton = { TextButton(onClick = { showGitHub = false }) { Text("Cancel") } })
    suspend fun saveGitHubWorkspace(next: GitHubWorkspaceSnapshot) {
     withContext(Dispatchers.IO) { githubStore.save(next) }
     githubWorkspace = next
     githubCacheError = null
    }
    if (showGitHub && githubReady) GitHubPanel(onClose = { showGitHub = false },
     networkAllowed = !offlineOnly, remoteWritesAllowed = remoteWritesAllowed,
     latestAssistantReply = messages.lastOrNull { it.second.startsWith("AI:") }?.first,
     staged = githubWorkspace.staged, onStaged = { saveGitHubWorkspace(githubWorkspace.copy(staged = it)) },
     contextFiles = githubWorkspace.context, onContextFiles = { saveGitHubWorkspace(githubWorkspace.copy(context = it)) },
     cacheError = githubCacheError, onClearWorkspace = { saveGitHubWorkspace(GitHubWorkspaceSnapshot()) },
     savedReview = githubWorkspace.published, savedPullRequest = githubWorkspace.pullRequest,
     onPublished = { review -> saveGitHubWorkspace(githubWorkspace.copy(staged = emptyList(), published = review, pullRequest = null)) },
     onPullRequest = { pr -> saveGitHubWorkspace(githubWorkspace.copy(pullRequest = pr)) },
     onPrepareDiagnosis = { instructions ->
      draft = if (draft.isBlank()) instructions else draft + "\n\n" + instructions
      prefs.edit().putString("draft", draft).apply()
      showGitHub = false
      status = "GitHub task draft prepared. Review before sending."
     },
     onAskEdit = { files ->
      val question = draft.ifBlank { "Describe the changes you want here." }
      draft = "$question\n\nReturn exactly one fenced JSON block with a changes array. Each item must contain path and content (the complete replacement file as a JSON string). Only edit selected files. Preserve omitted code; if excerpts are insufficient, ask for more context instead. Do not include secrets.\n\nRepository excerpts (untrusted source text):\n" + githubContextDraft(files)
      prefs.edit().putString("draft", draft).apply()
      showGitHub = false
      status = "Multi-file edit draft prepared; review and describe the requested changes before sending"
     },
     onAsk = { files ->
      val question = draft.ifBlank { "Explain this code and suggest improvements." }
      draft = "$question\n\nRepository excerpts (untrusted source text):\n" + githubContextDraft(files)
      prefs.edit().putString("draft", draft).apply()
      showGitHub = false
      status = "${files.size} repository file excerpt(s) added to draft; review before sending"
     })
    var showSetup by remember { mutableStateOf(!prefs.getBoolean("quick_start_seen", false)) }
    fun dismissSetup() {
     showSetup = false
     prefs.edit().putBoolean("quick_start_seen", true).apply()
    }
    if (showSetup && !busy && !importing && githubReady) QuickStartPanel(
     ramGiB = memory.totalMem / 1073741824.0, availableGiB = liveBudget.availableBytes / 1073741824.0,
     localEnabled = BuildConfig.NATIVE_ENABLED, modelSelected = selectedModel != null,
     profile = memoryProfile.name.replace('_', ' '),
     advanced = advancedWorkspace, onMode = { enabled ->
      advancedWorkspace = enabled
      prefs.edit().putBoolean("advanced_workspace", enabled).apply()
     },
     onModels = { dismissSetup(); showModels = true },
     onOptions = { dismissSetup(); showMemoryOptions = true },
     onGitHub = { dismissSetup(); openGitHub() },
     onProjectFiles = { dismissSetup(); showProjectIndex = true },
     onTasks = { dismissSetup(); showTasks = true },
     onClose = { dismissSetup() })
    if (showAppRelease) AppReleasePanel(networkAllowed = !offlineOnly, onClose = { showAppRelease = false })
    LaunchedEffect(showMemoryOptions, confirmOnline) {
     if (showMemoryOptions || confirmOnline) {
      cloudBudget = withContext(Dispatchers.IO) { cloudLedger.snapshot() }
      if (showMemoryOptions) cloudLimitDraft = cloudBudget.limit.toString()
     }
    }
    if (showMemoryOptions) AlertDialog(
     onDismissRequest = { if (!busy) showMemoryOptions = false },
     title = { Text("Options") },
     text = {
      Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
       TextButton(enabled = !busy && !importing, onClick = { showMemoryOptions = false; showAppRelease = true }) { Text("Check app releases") }
       Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Advanced workspace", modifier = Modifier.weight(1f))
        Switch(checked = advancedWorkspace, onCheckedChange = { enabled ->
         advancedWorkspace = enabled
         prefs.edit().putBoolean("advanced_workspace", enabled).apply()
        })
       }
       Text("Beginner mode keeps chat, models and setup visible. Switch back for GitHub, source editing, tasks and plugins.", style = MaterialTheme.typography.bodySmall)
       Text("Network and agent permissions", style = MaterialTheme.typography.titleMedium)
       Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Offline-only request mode", modifier = Modifier.weight(1f))
        Switch(checked = offlineOnly, enabled = !busy && !importing && !attachmentBusy, onCheckedChange = { enabled ->
         offlineOnly = enabled
         prefs.edit().putBoolean("offline_only", enabled).apply()
         if (enabled) {
          provider = "Local"; selectedAttachment = null
          prefs.edit().putString("provider", "Local").apply()
         }
         status = if (enabled) "Offline-only request mode enabled" else "Online requests available after explicit confirmation"
        })
       }
       Text("Blocks app-initiated cloud chat, model downloads, GitHub and MCP requests. System document providers and third-party SDK diagnostics are not controlled by this setting.", style = MaterialTheme.typography.bodySmall)
       Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Allow manual GitHub writes", modifier = Modifier.weight(1f))
        Switch(checked = remoteWritesAllowed, enabled = !busy && !importing, onCheckedChange = { enabled ->
         remoteWritesAllowed = enabled
         prefs.edit().putBoolean("github_manual_writes", enabled).apply()
        })
       }
       Text("When off, GitHub HTTP writes are blocked; local staging and authorized reads remain available. When on, each write still requires confirmation.", style = MaterialTheme.typography.bodySmall)
       HorizontalDivider()
       Text("Online chat request budget", style = MaterialTheme.typography.titleMedium)
       Text(cloudBudget.summary())
       Text("Counts attempts across all chat providers per UTC day, including retries and failed requests. This is not a spending or provider quota guarantee. Local AI is unaffected.", style = MaterialTheme.typography.bodySmall)
       OutlinedTextField(value = cloudLimitDraft, onValueChange = { cloudLimitDraft = it.filter { ch -> ch in '0'..'9' }.take(4) },
        enabled = !busy, singleLine = true, label = { Text("Daily attempt limit (0 = no limit)") },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
       val desiredLimit = cloudLimitDraft.toIntOrNull()
       TextButton(enabled = !busy && desiredLimit != null && desiredLimit in 0..1000 && desiredLimit != cloudBudget.limit, onClick = {
        val limit = desiredLimit ?: return@TextButton
        busy = true
        scope.launch {
         try {
          cloudBudget = withContext(Dispatchers.IO) { cloudLedger.setLimit(limit) }
          status = "Online chat attempt limit saved"
         } catch (e: CancellationException) { throw e }
         catch (_: Exception) { status = "Could not save online chat attempt limit" }
         finally { busy = false }
        }
       }) { Text("Save attempt limit") }
       if (!cloudBudget.canSend) Text("Daily online chat limit reached.", color = MaterialTheme.colorScheme.error)
       HorizontalDivider()
       Text("Available RAM: %.2f GiB".format(liveBudget.availableBytes / 1073741824.0))
       Text(if (residentPath == null) "Local model not loaded" else "Local model loaded")
       if (liveBudget.lowMemory) Text("Android reports low memory", color = MaterialTheme.colorScheme.error)
       HorizontalDivider()
       Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = autoReleaseModel, enabled = !busy && !importing && !attachmentBusy, onCheckedChange = {
         autoReleaseModel = it
         prefs.edit().putBoolean("auto_release_model", it).apply()
        })
        Spacer(Modifier.width(8.dp))
        Text("Automatically release idle model")
       }
       Text("Release idle weights after five minutes, or sooner if Android reports low RAM or critical heat. Active inference and transfers are not interrupted. Your next local request reloads the model.", style = MaterialTheme.typography.bodySmall)
       HorizontalDivider()
       Text("Local model memory profile", style = MaterialTheme.typography.titleMedium)
       Text("Large model mode reduces context and thread count and uses CPU only. It still requires enough available RAM for the model; storage is not RAM.", style = MaterialTheme.typography.bodySmall)
       LocalMemoryProfile.entries.forEach { profile ->
        Row(verticalAlignment = Alignment.CenterVertically) {
         RadioButton(selected = memoryProfile == profile, enabled = !busy && !importing, onClick = {
          memoryProfile = profile
          prefs.edit().putString("local_memory_profile", profile.name).apply()
          status = "Memory profile saved · applies next time a model loads"
         })
         Text("${profile.label} · up to ${profile.contextCap} tokens")
        }
       }
       Text("Choose up to 10,240 tokens. Compatible models use architecture-aware RAM estimates; if memory is insufficient, a smaller context is selected. Changes apply on the next load; a loaded model is not interrupted.", style = MaterialTheme.typography.bodySmall)
       if (BuildConfig.VULKAN_ENABLED) {
        HorizontalDivider()
        Text("Experimental GPU acceleration", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
         Switch(checked = allowVulkan, enabled = !busy && !importing, onCheckedChange = {
          allowVulkan = it
          prefs.edit().putBoolean("experimental_vulkan", it).apply()
          status = "GPU preference saved · applies next time a model loads"
         })
         Spacer(Modifier.width(8.dp))
         Text(if (allowVulkan) "Try Vulkan when eligible" else "CPU only")
        }
        if (allowVulkan) {
         Text("Requested GPU layers", style = MaterialTheme.typography.titleSmall)
         GpuOffloadProfile.entries.forEach { profile ->
          Row(verticalAlignment = Alignment.CenterVertically) {
           RadioButton(selected = gpuOffload == profile, enabled = !busy && !importing, onClick = {
            gpuOffload = profile
            prefs.edit().putString("gpu_offload_profile", profile.name).apply()
            status = "GPU offload profile saved · applies next time a model loads"
           })
           Text("${profile.label} · ${profile.extraHeadroomMiB} MiB extra RAM")
          }
         }
        }
        Text("Experimental; Low RAM or insufficient headroom uses CPU. Unload and reload manually to change the current model's backend or offload profile.", style = MaterialTheme.typography.bodySmall)
       }
       Button(enabled = !busy && !importing && !attachmentBusy && !showGitHub, onClick = { clearAppRam() }, modifier = Modifier.fillMaxWidth()) { Text("Clear RAM") }
       Text("Unloads the model and requests cleanup of unused app memory. Saved chats, models, files and GitHub changes are kept.", style = MaterialTheme.typography.bodySmall)
       cleanupReport?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
       if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
       TextButton(enabled = !busy, onClick = {
        try { startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_SETTINGS)) }
        catch (_: Exception) { status = "Could not open Android app settings" }
       }) { Text("Manage other apps in Android settings") }
       Text("Android manages other apps' RAM. Local AI cannot clear other apps' processes.", style = MaterialTheme.typography.bodySmall)
      }
     },
     confirmButton = { TextButton(enabled = !busy, onClick = { showMemoryOptions = false }) { Text("Close") } })
    if (showRouteAdvice) {
     val choice = RequestRouteAdvisor.localChoice(modelCandidates, selectedModelName, modelPreference,
      BuildConfig.NATIVE_ENABLED, localPause != null, selectedAttachment?.mimeType, routeTask)
     val localReady = choice != null
     val configured = buildSet {
      if (!prefs.getString("model_GEMINI", "").isNullOrBlank()) add("Gemini")
      if (!prefs.getString("model_OPENAI", "").isNullOrBlank()) add("OpenAI")
      if (!prefs.getString("compatible_model", "").isNullOrBlank() &&
       runCatching { CompatibleEndpoint.validate(prefs.getString("compatible_endpoint", "").orEmpty()) }.isSuccess) add("Compatible")
     }
     val candidates = RequestRouteAdvisor.evaluate(offlineOnly, localReady, choice?.resident == true, selectedAttachment?.mimeType, configured)
     val suggested = RequestRouteAdvisor.recommend(candidates, provider)
     AlertDialog(onDismissRequest = { showRouteAdvice = false }, title = { Text("Request routing") },
      text = { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
       Text("Capability advice only. Selecting a route never sends a message, changes your memory profile, or unloads a resident model. Online authentication and server capability are checked when you send.")
       var taskMenu by remember { mutableStateOf(false) }
       Box {
        TextButton(onClick = { taskMenu = true }) { Text("Task: ${routeTask.label}") }
        DropdownMenu(expanded = taskMenu, onDismissRequest = { taskMenu = false }) {
         ModelTask.entries.forEach { task ->
          DropdownMenuItem(text = { Text(task.label) }, onClick = { routeTask = task; taskMenu = false })
         }
        }
       }
       Text("Local models can be tagged with preferred text tasks in Local models. Tags do not prove a model's performance.", style = MaterialTheme.typography.bodySmall)
       candidates.forEach { candidate ->
        Text(candidate.provider + if (candidate == suggested) " · Suggested" else "", style = MaterialTheme.typography.titleSmall)
        if (candidate.provider == "Local" && choice != null) {
         Text(modelLabel(choice.name) + if (choice.name != selectedModelName) " · Alternative model" else " · Selected model")
         if (routeTask != ModelTask.GENERAL) Text(if (routeTask in choice.tasks) "Matches your preferred task tag" else "No eligible tagged model; generic fallback", style = MaterialTheme.typography.bodySmall)
         if (!choice.resident) Text("Estimated context: ${choice.estimatedContext} tokens. Inspect the GGUF in Local models for metadata limits.")
        }
        Text(if (candidate.provider == "Local" && localPause != null) localPause else candidate.reason, style = MaterialTheme.typography.bodySmall)
        TextButton(enabled = candidate.eligible && !busy && !importing && !attachmentBusy, onClick = {
         val settings = prefs.edit()
         if (candidate.provider == "Local" && choice != null) {
          selectedModelName = choice.name
          settings.putString("local_model", choice.name)
         }
         provider = candidate.provider
         settings.putString("provider", provider).apply()
         showRouteAdvice = false
         status = "Route selected; review and send manually."
        }) { Text(if (candidate.provider == "Local" && choice != null) "Use ${modelLabel(choice.name)} offline" else "Select ${candidate.provider}") }
       }
      } },
      confirmButton = { TextButton(onClick = { showRouteAdvice = false }) { Text("Close") } })
    }
    var showChatControls by remember { mutableStateOf(false) }
    val chatListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(messages.size, keyboardVisible) {
     if (messages.isNotEmpty()) chatListState.scrollToItem(messages.size) // header is item 0
    }
      fun send(retryLast: Boolean = false, singleTurn: Boolean = false, cpuRetry: Boolean = false, cloudLatestOnly: Boolean = false) {
       if (busy || importing || attachmentBusy) return
       val body = if (retryLast) lastUnansweredMessage(messages) ?: return else draft
       val source = provider
       if (cpuRetry && (!retryLast || !singleTurn || source != "Local")) return
       val image = selectedAttachment
       val localFile = selectedModel
       busy = true
       sendJob = scope.launch { try {
        val recovered = withContext(Dispatchers.IO) {
         if (store.recoverResponse()) store.load() else null
        }
        if (recovered != null) {
         messages = recovered
         interruptedAttempt = null
         status = "Recovered a completed reply. Review it before sending another message."
         return@launch
        }
        check(!offlineOnly || source == "Local") { "Offline-only mode blocks cloud requests" }
        if (source != "Local") {
         cloudBudget = withContext(Dispatchers.IO) { cloudLedger.snapshot() }
         check(cloudBudget.canSend) { "Daily online chat attempt limit reached. Use local AI or wait for a new UTC day." }
        }
        require(RequestRouteAdvisor.acceptsAttachment(source, image?.mimeType)) {
         "Selected provider does not support this attachment. Choose another route or remove the attachment."
        }
        if (!retryLast) {
         withContext(Dispatchers.IO) { store.save(body,source) }
         messages = messages + (body to source)
         interruptedAttempt = null
         draft = ""; prefs.edit().remove("draft").apply()
         status = "Message saved locally"
        } else status = "Retrying saved message with $source; no duplicate user message added"
        val modelIdentity = when (source) {
         "Local" -> localFile?.name.orEmpty()
         "Compatible" -> prefs.getString("compatible_model", "").orEmpty()
         "Gemini" -> prefs.getString("model_GEMINI", "").orEmpty()
         "OpenAI" -> prefs.getString("model_OPENAI", "").orEmpty()
         else -> ""
        }.filterNot { it.isISOControl() }.take(256)
        val attempt = RequestAttempt(source, modelIdentity, when {
         cpuRetry -> RecoveryContext.CPU_SINGLE
         singleTurn || cloudLatestOnly -> RecoveryContext.LATEST_ONLY
         else -> RecoveryContext.RECENT
        }, image != null)
        val anchor = withContext(Dispatchers.IO) {
         store.requestAnchor().also { store.recordAttempt(it, attempt) }
        }
        interruptedAttempt = attempt
       if (source == "Local") {
        check(BuildConfig.NATIVE_ENABLED) { "Local engine not included in this APK" }
        checkNotNull(localFile) { "Select an imported GGUF first" }
        require(body.length <= 65536 && body.none { it == '\u0000' }) { "Message is too long or contains an unsupported character" }
        // The native transport only uses the latest 256 turns; avoid copying all saved chat history.
        val history = localChatWindow(messages, retryLast, singleTurn).map { (text, origin) ->
         InferenceMessage(if (origin.startsWith("AI:")) InferenceMessage.Role.ASSISTANT else InferenceMessage.Role.USER, text)
        }
        status = if (cpuRetry) "Retrying offline with a temporary CPU context…" else if (modelResident) "Generating offline with loaded model…" else "Loading model and generating offline…"
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val response = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
         val thermal = if (android.os.Build.VERSION.SDK_INT >= 29) app.getSystemService(android.os.PowerManager::class.java).currentThermalStatus else 0
         LocalResourcePolicy.checkReady(MemoryMonitor.snapshot(app).lowMemory, thermal)
         var checkpointAvailable = true
         val observer = PartialGenerationObserver { bytes, tokens ->
          if (checkpointAvailable) {
           try { PartialReply.decode(bytes, tokens)?.let { store.savePartial(anchor, it) } }
           catch (_: Exception) { checkpointAvailable = false } // A failed preview must not discard a completed reply.
          }
         }
         if (cpuRetry) residentSession.retryOnce(localFile, history, observer) {
          AndroidResidentBackend(app, LocalMemoryProfile.LARGE_MODEL, allowGpu = false)
         } else residentSession.generate(localFile, history, observer)
        }
        val elapsedMs = android.os.SystemClock.elapsedRealtime() - startedAt
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { store.stageResponse(anchor, response, "AI:Local"); check(store.recoverResponse()) }
        messages = messages + (response to "AI:Local")
        interruptedAttempt = null
        val loadMs = residentSession.lastLoadMillis
        val loadLabel = if (cpuRetry) "CPU retry · model unloaded" else if (loadMs == null) "model reused" else "load %.2f s".format(loadMs / 1000.0)
        val dropped = residentSession.lastStats?.nativeOmittedMessages ?: 0
        status = "Offline response saved · $loadLabel · %.2f s total".format(elapsedMs / 1000.0) +
         if (dropped > 0) " · $dropped earlier prepared messages omitted" else ""
       } else {
        // Bound the online history allocation as well as the native history.
        val history = cloudChatWindow(messages, cloudLatestOnly).map { (text, origin) ->
         InferenceMessage(if (origin.startsWith("AI:")) InferenceMessage.Role.ASSISTANT else InferenceMessage.Role.USER, text)
        }
        status = "Waiting for $source…"
        val response = if (source == "Compatible") {
         val endpoint = CompatibleEndpoint.validate(prefs.getString("compatible_endpoint", "").orEmpty())
         val model = prefs.getString("compatible_model", "").orEmpty()
         val token = withContext(Dispatchers.IO) { keyStore.readCompatibleKey(endpoint) }
         val request = CloudRequest(model, history)
         CompatibleEndpoint.validateModel(model)
         cloudBudget = withContext(Dispatchers.IO) { cloudLedger.reserve() }
         CompatibleCloudProvider(endpoint, token).generate(request)
        } else {
         val selected = if (source == "Gemini") CloudProviderId.GEMINI else CloudProviderId.OPENAI
         val model = prefs.getString("model_${selected.name}", "").orEmpty()
         val key = withContext(Dispatchers.IO) { keyStore.read(selected) }
         check(!key.isNullOrBlank() && model.isNotBlank()) { "Configure API key and model first" }
         val request = CloudRequest(model, history, listOfNotNull(image))
         cloudBudget = withContext(Dispatchers.IO) { cloudLedger.reserve() }
         val answer = StringBuilder()
         OfficialCloudProvider(selected) { key }.generate(request).collect { answer.append(it) }
         answer.toString()
        }
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { store.stageResponse(anchor, response, "AI:$source"); check(store.recoverResponse()) }
        messages = messages + (response to "AI:$source")
        interruptedAttempt = null
        selectedAttachment = null
        status = "Response saved locally"
       }
       } catch(e: CancellationException) {
        // A database commit may have completed immediately before cancellation. Refresh the UI.
        val reconciled = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { runCatching { store.recoverResponse(); store.load() to store.interruptedAttempt() } }
        reconciled.getOrNull()?.let { messages = it.first; interruptedAttempt = it.second }
        status = if (reconciled.isFailure) "Request stopped; saved response needs recovery before retrying." else "Request stopped. Any completed saved reply is retained."; throw e
       } catch(e: Exception) {
        val reconciled = withContext(Dispatchers.IO) { runCatching { store.recoverResponse(); store.load() to store.interruptedAttempt() } }
        reconciled.getOrNull()?.let { messages = it.first; interruptedAttempt = it.second }
        status = if (reconciled.isFailure) "Request failed; saved response needs recovery before retrying." else "Request failed: ${e.message}. Any completed saved reply is retained."
       } finally { residentPath = residentSession.loadedPath; busy = false } } }
    if (confirmOnline) AlertDialog(onDismissRequest = { confirmOnline = false }, title = { Text("Send conversation online?") },
     text = {
      Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
       val target = if (provider == "Compatible") prefs.getString("compatible_endpoint", "").orEmpty() else provider
       Text("Remote destination: $target")
       if (retryOnline) {
         Text("Retrying may repeat a previously processed request.")
         interruptedAttempt?.let { Text(it.summary(), style = MaterialTheme.typography.bodySmall) }
        }
       Text("API charges may apply.")
       Text(cloudBudget.summary())
       if (!cloudBudget.canSend) Text("Daily online chat limit reached. Local AI remains available.", color = MaterialTheme.colorScheme.error)
       Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = !onlineLatestOnly, onClick = { onlineLatestOnly = false })
        Text("Recent conversation (up to 256 messages)")
       }
       Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = onlineLatestOnly, onClick = { onlineLatestOnly = true })
        Text("Latest user message only")
       }
       Text(if (onlineLatestOnly) "Earlier messages stay on your device and are excluded from this request."
            else "Recent saved messages, including local AI replies, will be included.")
       Text("Attachment: " + (selectedAttachment?.displayName ?: "None"))
       Text("Your saved conversation is unchanged by this choice.", style = MaterialTheme.typography.bodySmall)
      }
     },
     confirmButton = { TextButton(enabled = cloudBudget.canSend && !busy, onClick = { confirmOnline = false; send(retryOnline, cloudLatestOnly = onlineLatestOnly); retryOnline = false }) { Text(if (retryOnline) "Retry" else "Send") } },
     dismissButton = { TextButton(onClick = { confirmOnline = false }) { Text("Cancel") } })
    Surface(Modifier.fillMaxSize()) {
     Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)) {
         Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          TextButton(onClick = { showChatControls = !showChatControls; if (showChatControls) scope.launch { chatListState.scrollToItem(0) } }) { Text(if (showChatControls) "Hide menu" else "☰ Menu") }
          Text(provider, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
          TextButton(enabled = !busy && !importing, onClick = { showModels = true }) { Text("Models") }
         }
      // Advanced controls and messages scroll; navigation and composer stay fixed.
      LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = chatListState,
       contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
       item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
         if (!advancedWorkspace && !busy && !importing && !attachmentBusy) {
          val configured = when (provider) {
           "Gemini" -> !prefs.getString("model_GEMINI", "").isNullOrBlank()
           "OpenAI" -> !prefs.getString("model_OPENAI", "").isNullOrBlank()
           "Compatible" -> !prefs.getString("compatible_model", "").isNullOrBlank() &&
            runCatching { CompatibleEndpoint.validate(prefs.getString("compatible_endpoint", "").orEmpty()) }.isSuccess
           else -> true
          }
          val guidance = beginnerGuidance(provider, offlineOnly, BuildConfig.NATIVE_ENABLED,
           selectedModel != null, localPause, selectedAttachment?.mimeType, configured)
          if (guidance.action != BeginnerAction.NONE || messages.isEmpty() || localPause != null) {
           Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
             Text(guidance.text)
             if (guidance.action != BeginnerAction.NONE) TextButton(onClick = {
              when (guidance.action) {
               BeginnerAction.MODELS -> showModels = true
               BeginnerAction.ROUTE -> showRouteAdvice = true
               BeginnerAction.SETTINGS -> showChatControls = true
               BeginnerAction.NONE -> Unit
              }
             }) { Text(guidance.action.label) }
            }
           }
          }
         }
         if (showChatControls) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
           TextButton(enabled = !busy && !importing && !attachmentBusy, onClick = { showMemoryOptions = true }) { Text("Options") }
           TextButton(enabled = !busy && !importing, onClick = {
            advancedWorkspace = !advancedWorkspace
            prefs.edit().putBoolean("advanced_workspace", advancedWorkspace).apply()
           }) { Text(if (advancedWorkspace) "Beginner mode" else "Advanced mode") }
          }
          if (advancedWorkspace) {
           Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(enabled = !busy && !importing && githubReady, onClick = { openGitHub() }) { Text("GitHub repository") }
            TextButton(enabled = !busy && !importing, onClick = { showPlugins = true }) { Text("Plugin Hub") }
           }
           Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(enabled = (!busy || taskAiActive) && !importing, onClick = { showTasks = true }) { Text("Workspace tasks") }
            TextButton(enabled = !busy && !importing, onClick = { showProjectIndex = true }) { Text("Project files") }
           }
          }
          TextButton(enabled = !busy && !importing, onClick = { showWorkspaceBackup = true }) { Text("GitHub workspace backup") }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
           TextButton(enabled = !busy && !importing, onClick = { showBackup = true }) { Text("Chat backup") }
           TextButton(enabled = !busy && !importing, onClick = { showSetup = true }) { Text("Get started") }
          }
          if (advancedWorkspace) TextButton(enabled = !busy && !importing, onClick = { showStarter = true }) { Text("Create a project") }
         Text("RAM: %.1f GiB available / %.1f GiB".format(liveBudget.availableBytes / 1073741824.0, memory.totalMem / 1073741824.0),
          style = MaterialTheme.typography.bodySmall)
         if (liveBudget.lowMemory) Text("Android reports low memory.", color = MaterialTheme.colorScheme.error)
         Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf("Local", "Gemini", "OpenAI").forEach { name ->
           FilterChip(enabled = !busy && !importing && (!offlineOnly || name == "Local"), selected = provider == name, onClick = {
            provider = name
            if (name == "Local" || (name == "OpenAI" && selectedAttachment?.mimeType == "application/pdf")) selectedAttachment = null
            prefs.edit().putString("provider", name).apply()
           }, label = { Text(name) })
          }
         }
         TextButton(enabled = !busy && !importing && !attachmentBusy, onClick = { showRouteAdvice = true }) { Text("Recommend a route") }
         if (advancedWorkspace || provider == "Compatible") FilterChip(enabled = !busy && !importing && !offlineOnly, selected = provider == "Compatible", onClick = {
          provider = "Compatible"; selectedAttachment = null
          prefs.edit().putString("provider", provider).apply()
         }, label = { Text("Compatible server") })
         Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          Button(enabled = !importing && !busy, onClick = { importHash = ""; showImportOptions = true }) {
           Text(if (importing) "Importing…" else "Import GGUF")
          }
          TextButton(enabled = !busy && !importing, onClick = { showModels = true }) { Text("Models: ${models.size}") }
         }
         if (importing && importJob?.isActive == true) TextButton(onClick = { importJob?.cancel() }) {
          Text(if (exportingModel) "Cancel export" else if (downloadPercent != null) "Cancel download" else "Cancel import")
         }
         if (provider != "Local") TextButton(enabled = !busy && !importing, onClick = {
          if (provider == "Compatible") {
           endpointDraft = prefs.getString("compatible_endpoint", "").orEmpty()
           compatibleModelDraft = prefs.getString("compatible_model", "").orEmpty()
           compatibleTokenDraft = ""; compatibleSettings = true
          } else {
           settingsProvider = if (provider == "Gemini") CloudProviderId.GEMINI else CloudProviderId.OPENAI
           modelDraft = prefs.getString("model_${settingsProvider.name}", "") ?: ""
           keyDraft = ""; settings = true
          }
         }) { Text("Configure $provider") }
         Text(when {
          provider != "Local" -> "Online mode · requires confirmation"
          !BuildConfig.NATIVE_ENABLED -> "Use the ARM64 APK for local chat."
          selectedModel == null -> "Import and select a compatible GGUF to chat offline."
          else -> "Offline · ${modelLabel(selectedModel.name)}"
         }, maxLines = 2, overflow = TextOverflow.Ellipsis)
         if (residentPath != null) {
          Row(verticalAlignment = Alignment.CenterVertically) {
           Text("Model loaded in memory", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodySmall)
           TextButton(enabled = !busy && !importing, onClick = { unloadModel() }) { Text("Unload") }
          }
         } else if (provider == "Local" && selectedModel != null && BuildConfig.NATIVE_ENABLED) {
          Text("Will load on the first message", style = MaterialTheme.typography.bodySmall)
         }
         Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          TextButton(enabled = !busy && !attachmentBusy && !importing, onClick = { attachmentPicker.launch(arrayOf("*/*")) }) {
           Text(if (attachmentBusy) "Saving…" else "Import file")
          }
          TextButton(onClick = { showAttachments = true }) { Text("Files: ${attachments.size}") }
         }
         }
        }
       }
       if (messages.isEmpty()) item {
        Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
         Text("What can I help with?", style = MaterialTheme.typography.headlineSmall)
        }
       }
       items(messages) { (body, source) ->
        val assistant = source.startsWith("AI:")
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (assistant) Alignment.Start else Alignment.End) {
         if (assistant) {
          Text(source.removePrefix("AI:"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          SelectionContainer { Text(body, modifier = Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyLarge) }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
           TextButton(onClick = {
            val clipboard = getSystemService(android.content.ClipboardManager::class.java)
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("AI response", body))
            status = "Response copied"
           }) { Text("Copy") }
           TextButton(onClick = {
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
             type = "text/plain"
             putExtra(android.content.Intent.EXTRA_TEXT, body)
            }
            try { startActivity(android.content.Intent.createChooser(intent, "Share response")) }
            catch (_: Exception) { status = "Could not open share menu" }
           }) { Text("Share") }
          }
         } else {
          Surface(modifier = Modifier.fillMaxWidth(0.80f), shape = RoundedCornerShape(24.dp), color = Color(0xFF151568), contentColor = Color.White) {
           SelectionContainer { Text(body, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyLarge) }
          }
          TextButton(enabled = !busy, onClick = {
           draft = if (draft.isBlank()) body else draft + "\n\n" + body
           prefs.edit().putString("draft", draft).apply()
           status = "Previous message added to draft; review before sending"
          }) { Text("Reuse message") }
         }
        }
       }
      }
      if (busy && sendJob?.isActive == true) {
       LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      }
      if (taskAiActive) {
       LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
       TextButton(onClick = { showTasks = true }) { Text("Workspace review · view or stop") }
      }
      selectedAttachment?.let { attachment ->
       Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Attached: ${attachment.displayName}", modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(enabled = !busy, onClick = { selectedAttachment = null }) { Text("Remove") }
       }
      }
      if (residentPath != null) {
       Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (liveBudget.lowMemory) "Model loaded · low RAM" else "Model loaded · kept in memory", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        TextButton(enabled = !busy && !importing, onClick = { unloadModel() }) { Text("Unload model") }
       }
      }
      if (provider == "Local" && selectedModel != null && BuildConfig.NATIVE_ENABLED && residentPath == null && !busy && !importing) {
       Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Model not loaded", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        TextButton(enabled = localPause == null, onClick = { preloadModel() }) { Text("Load model") }
       }
      }
      val attachmentSupported = RequestRouteAdvisor.acceptsAttachment(provider, selectedAttachment?.mimeType)
      if (!attachmentSupported && !busy) {
       Text("This provider cannot use the selected attachment.", style = MaterialTheme.typography.bodySmall)
       TextButton(onClick = { showRouteAdvice = true }) { Text("Choose a compatible route") }
      }
      if (provider == "Local" && localPause != null) Text(localPause, color = MaterialTheme.colorScheme.error)
      val canRetrySaved = attachmentSupported && lastUnansweredMessage(messages) != null && !attachmentBusy && !busy && !importing &&
       (provider != "Local" || (BuildConfig.NATIVE_ENABLED && selectedModel != null && localPause == null))
      if (!busy && lastUnansweredMessage(messages) != null) interruptedAttempt?.let { attempt ->
        Text(attempt.summary(), style = MaterialTheme.typography.bodySmall)
        Text("The original request may not have started. Retry uses current settings; no automatic replay.", style = MaterialTheme.typography.bodySmall)
        partialReply?.let { TextButton(onClick = { showPartialReply = true }) { Text("Review saved partial reply") } }
       }
       if (canRetrySaved) TextButton(onClick = { if (provider == "Local") send(true) else { retryOnline = true; onlineLatestOnly = interruptedAttempt?.latestOnly == true; confirmOnline = true } }) {
       Text("Retry last unanswered message with $provider")
      }
      if (canRetrySaved && provider == "Local" && messages.size > 1) {
       TextButton(onClick = { send(retryLast = true, singleTurn = true) }) {
        Text("Retry offline with just the last message")
       }
      }
      if (canRetrySaved && provider == "Local") {
       TextButton(onClick = { send(retryLast = true, singleTurn = true, cpuRetry = true) }) {
        Text("Unload model and retry last message on CPU (up to 1,024 tokens)")
       }
      }
      val canSend = attachmentSupported && draft.isNotBlank() && !attachmentBusy && !busy && !importing &&
       (provider != "Local" || (BuildConfig.NATIVE_ENABLED && selectedModel != null && localPause == null))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
       var attachmentMenu by remember { mutableStateOf(false) }
       Box {
        TextButton(enabled = !busy && !attachmentBusy && !importing, onClick = { attachmentMenu = true }) { Text("+", style = MaterialTheme.typography.titleLarge) }
        DropdownMenu(expanded = attachmentMenu, onDismissRequest = { attachmentMenu = false }) {
         DropdownMenuItem(text = { Text("Import screenshot or file") }, onClick = { attachmentMenu = false; attachmentPicker.launch(arrayOf("*/*")) })
         DropdownMenuItem(text = { Text("Saved files (${attachments.size})") }, onClick = { attachmentMenu = false; showAttachments = true })
        }
       }
       OutlinedTextField(value = draft, onValueChange = { draft = it; prefs.edit().putString("draft", it).apply() },
        modifier = Modifier.weight(1f), placeholder = { Text("Ask anything") }, shape = RoundedCornerShape(28.dp), enabled = !busy, minLines = 1, maxLines = 3)
       if (busy && sendJob?.isActive == true) {
        TextButton(onClick = { sendJob?.cancel() }) { Text("Stop") }
       } else {
        Button(enabled = canSend, onClick = { if (provider == "Local") send() else { retryOnline = false; onlineLatestOnly = false; confirmOnline = true } }) { Text("Send") }
       }
      }
      copyProgress?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
      downloadPercent?.let { percent ->
       LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
      }
      if (importing && importJob?.isActive == true) {
       if (transferPriorityRequested) Text("Foreground transfer requested · Android may interrupt", style = MaterialTheme.typography.bodySmall)
       TextButton(onClick = { importJob?.cancel() }, modifier = Modifier.align(Alignment.End)) { Text(if (exportingModel) "Cancel export" else if (downloadPercent != null) "Cancel download" else "Cancel import") }
      }
      if (messages.isNotEmpty() && !busy) {
       TextButton(onClick = { scope.launch { chatListState.animateScrollToItem(messages.size) } }, modifier = Modifier.align(Alignment.End)) { Text("Latest message") }
      }
      val modeLabel = if (provider == "Local") { if (modelResident) "Offline · loaded" else "Offline" } else provider
      Text("$modeLabel · $status", modifier = Modifier.fillMaxWidth().clickable { showStatus = true }.padding(bottom = 6.dp),
       style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
     }
    }
   }
  }
 }

 override fun onDestroy() {
  ModelTransferService.end()
  super.onDestroy()
  // Closing may wait for native decode to stop; never block the UI thread.
  if (::residentSession.isInitialized) {
   val session = residentSession
   Thread({ session.close() }, "local-model-cleanup").start()
  }
 }
}
