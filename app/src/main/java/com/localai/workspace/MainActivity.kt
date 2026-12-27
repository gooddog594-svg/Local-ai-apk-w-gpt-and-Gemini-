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

class ChatStore(context: Context): SQLiteOpenHelper(context, "workspace.db", null, 1) {
 override fun onCreate(db: SQLiteDatabase) { db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY, body TEXT NOT NULL, provider TEXT NOT NULL)") }
 override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { error("Migration required") }
 fun save(body: String, provider: String) { writableDatabase.execSQL("INSERT INTO messages(body,provider) VALUES(?,?)", arrayOf(body,provider)) }
 fun load(): List<Pair<String,String>> = readableDatabase.rawQuery("SELECT body,provider FROM messages ORDER BY id",null).use { c -> buildList { while(c.moveToNext()) add(c.getString(0) to c.getString(1)) } }
}

class MainActivity: ComponentActivity() {
 private lateinit var store: ChatStore
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  store = ChatStore(applicationContext).apply { setWriteAheadLoggingEnabled(true) }
  val prefs = getSharedPreferences("workspace", MODE_PRIVATE)
  val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
  setContent {
   MaterialTheme(colorScheme = if(isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
    var provider by remember { mutableStateOf(prefs.getString("provider","Local") ?: "Local") }
    var draft by remember { mutableStateOf(prefs.getString("draft", "") ?: "") }
    var messages by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
    var status by remember { mutableStateOf("Loading saved messages…") }
    var busy by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    var sendJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var confirmOnline by remember { mutableStateOf(false) }
    val keyStore = remember { ApiKeyStore(applicationContext) }
    var settings by remember { mutableStateOf(false) }
    var confirmRemoveKey by remember { mutableStateOf(false) }
    var removeKeyTarget by remember { mutableStateOf(CloudProviderId.GEMINI) }
    if (confirmRemoveKey) AlertDialog(onDismissRequest = { confirmRemoveKey = false }, title = { Text("Remove saved API key?") }, text = { Text("This removes the key from this device, not from your provider account.") }, confirmButton = { TextButton(onClick = { confirmRemoveKey = false; val target = removeKeyTarget; busy = true; scope.launch { try { withContext(Dispatchers.IO) { keyStore.remove(target) }; status = "API key removed" } catch (e: CancellationException) { throw e } catch (e: Exception) { status = "Could not remove API key" } finally { busy = false } } }) { Text("Remove") } }, dismissButton = { TextButton(onClick = { confirmRemoveKey = false }) { Text("Cancel") } })
    var keyDraft by remember { mutableStateOf("") }
    var modelDraft by remember { mutableStateOf("") }
    var settingsProvider by remember { mutableStateOf(CloudProviderId.GEMINI) }
    if (settings) {
     AlertDialog(onDismissRequest = { settings = false; keyDraft = "" },
      title = { Text("${settingsProvider.name} settings") },
      text = { Column {
       OutlinedTextField(value = modelDraft, onValueChange = { modelDraft = it }, label = { Text("API model ID") })
       OutlinedTextField(value = keyDraft, onValueChange = { keyDraft = it }, label = { Text("New API key (optional)") },
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
       Text("API usage may incur charges. Keys are encrypted on this device.")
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
    var models by remember { mutableStateOf(emptyList<java.io.File>()) }
    var selectedModelName by remember { mutableStateOf(prefs.getString("local_model", null)) }
    val selectedModel = models.firstOrNull { it.name == selectedModelName }
    var showModels by remember { mutableStateOf(false) }
    var removeModel by remember { mutableStateOf<java.io.File?>(null) }
    var liveBudget by remember { mutableStateOf(MemoryMonitor.snapshot(applicationContext)) }
    LaunchedEffect(Unit) {
     while (true) {
      liveBudget = withContext(Dispatchers.IO) { MemoryMonitor.snapshot(applicationContext) }
      kotlinx.coroutines.delay(3000)
     }
    }
    var importing by remember { mutableStateOf(false) }
    var importJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    removeModel?.let { model ->
     AlertDialog(onDismissRequest = { removeModel = null }, title = { Text("Delete imported model?") },
      text = { Text("Remove ${model.name} from app storage? Your original file is unaffected.") },
      confirmButton = { TextButton(onClick = { removeModel = null; importing = true; scope.launch {
       try { models = withContext(Dispatchers.IO) { library.remove(model); library.list() }
        if (selectedModelName == model.name) {
         selectedModelName = null
         prefs.edit().remove("local_model").apply()
        }
        status = "Model deleted" }
       catch (e: CancellationException) { throw e }
       catch (e: Exception) { status = "Model deletion failed: ${e.message}" }
       finally { importing = false }
      } }) { Text("Delete") } },
      dismissButton = { TextButton(onClick = { removeModel = null }) { Text("Cancel") } })
    }

    var attachmentBusy by remember { mutableStateOf(false) }
    val attachmentStore = remember { AttachmentStore(applicationContext) }
    var attachments by remember { mutableStateOf(emptyList<ChatAttachment>()) }
    var showAttachments by remember { mutableStateOf(false) }
    var selectedAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var deleteAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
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
         if (attachment.mimeType in setOf("image/png", "image/jpeg", "image/webp", "text/plain", "application/pdf")) TextButton(enabled = !busy && provider != "Local" && (attachment.mimeType != "application/pdf" || provider == "Gemini"), onClick = { selectedAttachment = attachment; showAttachments = false }) { Text("Attach to next online message") }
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
     if (uri != null) {
      importing = true
      importJob = scope.launch {
       try {
        val imported = kotlinx.coroutines.runInterruptible(Dispatchers.IO) { library.importModel(uri) }
        models = withContext(Dispatchers.IO) { library.list() }
        selectedModelName = imported.name
        prefs.edit().putString("local_model", imported.name).apply()
        status = "Model imported and selected"
       } catch (e: CancellationException) { throw e }
       catch (e: Exception) { status = "Import failed: ${e.message ?: "Unknown error"}" }
       finally { importing = false }
      }
     }
    }
    LaunchedEffect(Unit) {
     try {
      models = withContext(Dispatchers.IO) { library.recoverInterruptedImports(); library.list() }
     } catch (e: CancellationException) { throw e }
     catch (e: Exception) { status = "Could not restore model library" }
    }
    LaunchedEffect(Unit) { try { messages = withContext(Dispatchers.IO) { store.load() }; status = "Saved workspace loaded" } catch(e: Exception) { status = "Could not load: ${e.message}" } finally { busy = false } }
    var downloadEntry by remember { mutableStateOf<CatalogModel?>(null) }
    var downloadFilename by remember { mutableStateOf("") }
    var downloadPercent by remember { mutableStateOf<Int?>(null) }
    downloadEntry?.let { entry ->
     AlertDialog(onDismissRequest = { downloadEntry = null },
      title = { Text("Download " + entry.name) },
      text = { Column {
       Text("A suggested Q4 filename is filled in. If unavailable, check the publisher's model page. Downloads may use significant mobile data; Wi-Fi is recommended.")
       OutlinedTextField(value = downloadFilename, onValueChange = { downloadFilename = it }, label = { Text("GGUF filename") }, singleLine = true)
      } },
      confirmButton = { TextButton(enabled = !busy && !importing && downloadFilename.matches(Regex("[A-Za-z0-9._-]+\\.gguf")), onClick = {
       val filename = downloadFilename
       downloadEntry = null
       showModels = false
       importing = true
       downloadPercent = 0
       status = "Connecting to model server…"
       importJob = scope.launch {
        try {
         val imported = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
          var lastPercent = -1
          val started = android.os.SystemClock.elapsedRealtime()
          ModelDownloader(library).download(entry.repository, filename) { received, total ->
           val percent = (received.toDouble() / total * 100).toInt().coerceIn(0, 100)
           if (percent != lastPercent) {
            lastPercent = percent
            val elapsed = (android.os.SystemClock.elapsedRealtime() - started).coerceAtLeast(1L) / 1000.0
            val rate = received / elapsed
            val eta = if (rate > 0) ((total - received) / rate).toLong().coerceAtLeast(0) else 0L
            val detail = "%.1f / %.1f MiB · %.2f MiB/s · ~%ds left".format(received / 1048576.0, total / 1048576.0, rate / 1048576.0, eta)
            runOnUiThread { if (importing && downloadPercent != null) { downloadPercent = percent; status = detail } }
           }
          }
         }
         models = withContext(Dispatchers.IO) { library.list() }
         selectedModelName = imported.name
         prefs.edit().putString("local_model", imported.name).apply()
         status = "Model downloaded and selected"
        } catch (e: CancellationException) { status = "Download cancelled"; throw e }
        catch (e: Exception) { status = "Download failed: ${e.message ?: "Unknown error"}" }
        finally { importing = false; downloadPercent = null }
       }
      }) { Text("Download") } },
      dismissButton = { TextButton(onClick = { downloadEntry = null }) { Text("Cancel") } })
    }
    if (showModels) {
     AlertDialog(onDismissRequest = { showModels = false },
      title = { Text("Local models · ${models.size}") },
      text = {
       LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Storage used: %.2f GiB".format(models.sumOf { it.length() } / 1073741824.0)) }
        if (models.isEmpty()) item { Text("No models imported yet.") }
        item { Text("Browse starter models") }
        items(ModelCatalog.entries) { entry ->
         Column {
          Text(entry.name)
          Text(entry.description, style = MaterialTheme.typography.bodySmall)
          TextButton(onClick = {
           try {
            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(entry.pageUrl)))
           } catch (e: Exception) { status = "Could not open model page" }
          }) { Text("View model downloads") }
          TextButton(enabled = !busy && !importing, onClick = { downloadFilename = entry.suggestedFilename; showModels = false; downloadEntry = entry }) { Text("Download into app") }
         }
        }
        items(models) { model ->
         val size = model.length()
         val budget = liveBudget
         val plan = LocalModelPlanner.choose(size.coerceAtLeast(1L), budget, Runtime.getRuntime().availableProcessors())
         Column {
          Text(model.name)
          Text("%.2f GiB · %s".format(size / 1073741824.0,
           if (plan != null) "Estimated to fit" else "Insufficient available RAM"))
          if (plan != null) Text("Suggested context: ${plan.contextTokens} tokens · ${plan.threads} CPU threads", style = MaterialTheme.typography.bodySmall)
          Text("RAM estimate only; actual requirements depend on the model.", style = MaterialTheme.typography.bodySmall)
          TextButton(enabled = !busy && !importing && plan != null, onClick = {
           selectedModelName = model.name
           prefs.edit().putString("local_model", model.name).apply()
           showModels = false
          }) { Text(if (selectedModelName == model.name) "Selected" else "Select for local chat") }
          TextButton(enabled = !busy && !importing, onClick = { showModels = false; removeModel = model }) { Text("Delete imported model") }
         }
        }
       }
      },
      confirmButton = { TextButton(onClick = { showModels = false }) { Text("Close") } })
    }
    val chatListState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) chatListState.scrollToItem(messages.lastIndex) }
    Surface(Modifier.fillMaxSize()) {
     Column(Modifier.safeDrawingPadding().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("Local AI w GPT and Gemini", style = MaterialTheme.typography.headlineSmall)
      Text("Device RAM: %.1f GiB · Available: %.1f GiB".format(memory.totalMem / 1073741824.0, liveBudget.availableBytes / 1073741824.0))
      if (liveBudget.lowMemory) Text("Android reports low memory. Avoid loading large models.", color = MaterialTheme.colorScheme.error)
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Local", "Gemini", "OpenAI").forEach { name -> FilterChip(enabled = !busy, selected = provider == name, onClick = { provider = name; if (name == "Local" || (name == "OpenAI" && selectedAttachment?.mimeType == "application/pdf")) selectedAttachment = null; prefs.edit().putString("provider",name).apply() }, label = { Text(name) }) } }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
       Button(enabled = !importing && !busy, onClick = { picker.launch(arrayOf("application/octet-stream", "*/*")) }) {
        Text(if (importing) "Importing…" else "Import GGUF")
       }
       TextButton(onClick = { showModels = true }) { Text("Models: ${models.size}") }
       if (importing && importJob?.isActive == true) TextButton(onClick = { importJob?.cancel() }) { Text(if (downloadPercent != null) "Cancel download" else "Cancel import") }
      }
      if (provider != "Local") TextButton(enabled = !busy, onClick = {
       settingsProvider = if (provider == "Gemini") CloudProviderId.GEMINI else CloudProviderId.OPENAI
       modelDraft = prefs.getString("model_${settingsProvider.name}", "") ?: ""
       keyDraft = ""; settings = true
      }) { Text("Configure $provider") }
      Text(when {
       provider != "Local" -> "Online mode sends your saved conversation to the selected provider."
       !BuildConfig.NATIVE_ENABLED -> "This APK does not include the local engine. Use the ARM64 native preview."
       selectedModel == null -> "Import and select a compatible instruct GGUF to chat offline."
       else -> "Offline · ${selectedModel.name} · model loads on each request"
      })
      LazyColumn(Modifier.weight(1f), state = chatListState, verticalArrangement = Arrangement.spacedBy(8.dp)) { items(messages) { (body, source) -> Card { Column(Modifier.padding(12.dp)) { Text(if (source.startsWith("AI:")) source.removePrefix("AI:") else "You · $source", style = MaterialTheme.typography.labelMedium); Text(body) } } } }
      TextButton(enabled = !busy && !attachmentBusy && !importing, onClick = { attachmentPicker.launch(arrayOf("*/*")) }) { Text(if (attachmentBusy) "Saving file…" else "Import screenshot or file") }
      TextButton(onClick = { showAttachments = true }) { Text("Saved files: ${attachments.size}") }
      selectedAttachment?.let { image ->
       Row { Text("Attached: ${image.displayName} · ${java.io.File(image.privateFilePath).length() / 1000} KB", modifier = Modifier.weight(1f)); TextButton(enabled = !busy, onClick = { selectedAttachment = null }) { Text("Remove") } }
      }
      OutlinedTextField(value = draft, onValueChange = { draft = it; prefs.edit().putString("draft",it).apply() }, modifier = Modifier.fillMaxWidth(), label = { Text("Message draft") }, enabled = !busy)
      val send: () -> Unit = { val body = draft; val source = provider; val image = selectedAttachment; val localFile = selectedModel; busy = true; sendJob = scope.launch { try { withContext(Dispatchers.IO) { store.save(body,source) }; messages = messages + (body to source); draft = ""; prefs.edit().remove("draft").apply(); status = "Message saved locally"
       if (source == "Local") {
        check(BuildConfig.NATIVE_ENABLED) { "Local engine not included in this APK" }
        checkNotNull(localFile) { "Select an imported GGUF first" }
        val history = messages.map { (text, origin) ->
         InferenceMessage(if (origin.startsWith("AI:")) InferenceMessage.Role.ASSISTANT else InferenceMessage.Role.USER, text)
        }
        PromptBudget.forLocalChat(history)
        status = "Loading model and generating offline…"
        val response = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
         NativeModel().use { engine ->
          engine.loadAdaptive(localFile, applicationContext)
          if (Thread.currentThread().isInterrupted) throw InterruptedException("Local request cancelled")
          engine.generate(history)
         }
        }
        withContext(Dispatchers.IO) { store.save(response, "AI:Local") }
        messages = messages + (response to "AI:Local")
        status = "Offline response saved locally"
       } else {
        val selected = if (source == "Gemini") CloudProviderId.GEMINI else CloudProviderId.OPENAI
        val model = prefs.getString("model_${selected.name}", "") ?: ""
        val key = withContext(Dispatchers.IO) { keyStore.read(selected) }
        check(!key.isNullOrBlank() && model.isNotBlank()) { "Configure API key and model first" }
        val history = messages.map { (text, origin) ->
         InferenceMessage(if (origin.startsWith("AI:")) InferenceMessage.Role.ASSISTANT else InferenceMessage.Role.USER, text)
        }
        status = "Waiting for $source…"
        val answer = StringBuilder()
        OfficialCloudProvider(selected) { key }.generate(CloudRequest(model, history, listOfNotNull(image))).collect { answer.append(it) }
        val response = answer.toString()
        withContext(Dispatchers.IO) { store.save(response, "AI:$source") }
        messages = messages + (response to "AI:$source")
        selectedAttachment = null
        status = "Response saved locally"
       }
       } catch(e: CancellationException) { status = "Request cancelled"; throw e } catch(e: Exception) { status = "Request failed: ${e.message}" } finally { busy = false } } }
      Button(enabled = draft.isNotBlank() && !busy && !importing && (provider != "Local" || (BuildConfig.NATIVE_ENABLED && selectedModel != null && !liveBudget.lowMemory)), onClick = { if (provider == "Local") send() else confirmOnline = true }) { Text(if (provider == "Local") "Send offline" else "Send online") }
      if (busy && sendJob?.isActive == true) TextButton(onClick = { sendJob?.cancel() }) { Text("Cancel request") }
      if (confirmOnline) AlertDialog(onDismissRequest = { confirmOnline = false }, title = { Text("Send conversation online?") }, text = { Text("Your saved chat, new message and any selected attachment will be sent to $provider. API charges may apply.") }, confirmButton = { TextButton(onClick = { confirmOnline = false; send() }) { Text("Send") } }, dismissButton = { TextButton(onClick = { confirmOnline = false }) { Text("Cancel") } })
      downloadPercent?.let { percent ->
       LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
       Text("Model download: $percent%", style = MaterialTheme.typography.bodySmall)
      }
      Text(status, style = MaterialTheme.typography.bodySmall)
     }
    }
   }
  }
 }
}
