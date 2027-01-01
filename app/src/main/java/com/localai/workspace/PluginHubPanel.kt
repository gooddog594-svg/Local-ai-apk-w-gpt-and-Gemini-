package com.localai.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun PluginHubPanel(onClose: () -> Unit, onPrepareChat: ((String) -> Unit)? = null, networkAllowed: Boolean = true, latestAssistantReply: String? = null, resourcePause: String? = null) {
    val livePause = rememberUpdatedState(resourcePause)
    val context = LocalContext.current
    val resourcePrefs = remember { context.getSharedPreferences("plugin_resource_limits", android.content.Context.MODE_PRIVATE) }
    var resourceProfile by remember { mutableStateOf(McpResourceProfile.fromSaved(resourcePrefs.getString("mcp_profile", null))) }
    var mcpUsage by remember { mutableStateOf<PluginSessionUsage?>(null) }
    fun remoteClient(endpoint: String, token: String): McpDiscovery {
        check(networkAllowed) { "Offline-only mode blocks MCP network requests" }
        return McpDiscovery(endpoint, token).withResourceProfile(resourceProfile).withResourceMonitor { livePause.value }
    }
    suspend fun <T> runMcp(endpoint: String, token: String, action: (McpDiscovery) -> T): T {
        val client = remoteClient(endpoint, token)
        mcpUsage = null
        try { return runInterruptible(Dispatchers.IO) { action(client) } }
        finally { mcpUsage = client.lastUsage }
    }
    var raw by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PluginManifest?>(null) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val historyStore = remember { ToolResultStore(context.noBackupFilesDir) }
    var history by remember { mutableStateOf(emptyList<SavedToolResult>()) }
    var historyReady by remember { mutableStateOf(false) }
    var historyBusy by remember { mutableStateOf(false) }
    var historyStatus by remember { mutableStateOf("") }
    LaunchedEffect(historyStore) {
        try { history = withContext(Dispatchers.IO) { historyStore.load() }; historyReady = true }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { historyStatus = "Saved result history could not be restored. Existing data was not changed." }
    }
    fun saveResult(kind: String, output: String) {
        if (!historyReady || historyBusy || history.size >= 20 || output.isBlank()) return
        historyBusy = true
        scope.launch {
            try {
                history = withContext(Dispatchers.IO) { historyStore.add(kind, output) }
                historyStatus = if (output.length > 4000) "Saved the first 4,000 characters." else "Saved result privately."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { historyStatus = "Could not save result." }
            finally { historyBusy = false }
        }
    }
    fun removeResult(id: String) {
        if (!historyReady || historyBusy) return
        historyBusy = true
        scope.launch {
            try { history = withContext(Dispatchers.IO) { historyStore.remove(id) }; historyStatus = "Saved result removed." }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { historyStatus = "Could not remove result." }
            finally { historyBusy = false }
        }
    }
    val savedPrefs = remember { context.getSharedPreferences("plugin_metadata", android.content.Context.MODE_PRIVATE) }
    var versions by remember { mutableStateOf(emptyList<StoredPluginVersion>()) }
    val saved = versions.map { it.active }
    var rollbackReview by remember { mutableStateOf<StoredPluginVersion?>(null) }
    var storageReady by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var versionStatus by remember { mutableStateOf("") }
    fun readSaved(): List<StoredPluginVersion> = PluginVersionCatalog.read(savedPrefs.all)
    LaunchedEffect(Unit) {
        try {
            versions = withContext(Dispatchers.IO) { readSaved() }
            storageReady = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Saved plugin metadata could not be restored." }
    }
    fun changeVersions(success: String, change: (List<StoredPluginVersion>) -> Map<String, String?>) {
        if (!storageReady || saving) return
        saving = true
        rollbackReview = null
        versionStatus = ""
        scope.launch {
            try {
                versions = withContext(Dispatchers.IO) {
                    synchronized(PluginVersionCatalog) {
                        val changes = change(readSaved())
                        if (changes.isNotEmpty()) {
                            val edit = savedPrefs.edit()
                            changes.forEach { (key, value) ->
                                if (value == null) edit.remove(key) else edit.putString(key, value)
                            }
                            check(edit.commit())
                        }
                        readSaved()
                    }
                }
                versionStatus = success
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { versionStatus = "Could not change saved plugin metadata; review again (maximum 32 entries)." }
            finally { saving = false }
        }
    }
    fun changeSaved(id: String, manifest: String?) {
        changeVersions(if (manifest == null) "Plugin and its recovery copy removed." else "Plugin metadata saved.") {
            PluginVersionCatalog.replace(it, id, manifest)
        }
    }
    val serverPrefs = remember { context.getSharedPreferences("mcp_servers", android.content.Context.MODE_PRIVATE) }
    var servers by remember { mutableStateOf(serverPrefs.getStringSet("endpoints", emptySet())?.toSet() ?: emptySet()) }
    var endpoint by remember { mutableStateOf(serverPrefs.getString("last_endpoint", "").orEmpty().takeIf { it in servers }.orEmpty()) }
    var bearerToken by remember { mutableStateOf("") }
    fun saveServers(next: Set<String>) {
        if (next.size > 16) return
        val update = serverPrefs.edit().putStringSet("endpoints", next.toSet())
        if (serverPrefs.getString("last_endpoint", null).orEmpty() !in next) update.remove("last_endpoint")
        if (serverPrefs.getString("last_tool_endpoint", null).orEmpty() !in next) update.remove("last_tool_endpoint").remove("last_tool_names")
        update.apply()
        servers = next
    }
    var discoveryBusy by remember { mutableStateOf(false) }
    var localToolBusy by remember { mutableStateOf(false) }
    var mcpJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var discoveryResult by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var discoveryError by remember { mutableStateOf("") }
    fun selectEndpoint(value: String) {
        endpoint = value
        bearerToken = ""
        discoveryResult = null
        discoveryError = ""
    }
    var selectedTools by remember(discoveryResult) { mutableStateOf(emptySet<Int>()) }
    var toolGoal by remember(discoveryResult) { mutableStateOf("") }
    var recommendations by remember(discoveryResult) { mutableStateOf<List<RecommendedMcpTool>?>(null) }
    LaunchedEffect(discoveryResult) {
        val catalog = discoveryResult ?: return@LaunchedEffect
        if (endpoint in servers && serverPrefs.getString("last_tool_endpoint", null) == endpoint) {
            val names = serverPrefs.getStringSet("last_tool_names", emptySet()).orEmpty()
            if (names.size <= 16) selectedTools = McpToolMatcher.restoreSelection(names, catalog.getJSONArray("tools"))
        }
    }
    var promptPreview by remember(discoveryResult, selectedTools) { mutableStateOf("") }
    var proposalText by remember(discoveryResult, selectedTools) { mutableStateOf("") }
    var reviewText by remember(discoveryResult, selectedTools, proposalText) { mutableStateOf("") }
    var trustedApproval by remember(discoveryResult, selectedTools, proposalText, reviewText) { mutableStateOf(false) }
    var toolResult by remember(discoveryResult, selectedTools, proposalText) { mutableStateOf<McpToolResult?>(null) }
    var executing by remember { mutableStateOf(false) }
    var contextKind by remember(discoveryResult) { mutableStateOf("") }
    var contextItem by remember(discoveryResult) { mutableStateOf<org.json.JSONObject?>(null) }
    var contextArgs by remember(discoveryResult, contextItem) { mutableStateOf("{}") }
    var contextReview by remember(discoveryResult, contextItem, contextArgs) { mutableStateOf<McpContextReview?>(null) }
    var contextApproved by remember(contextReview) { mutableStateOf(false) }
    var contextResult by remember(discoveryResult, contextItem, contextArgs) { mutableStateOf<McpContextResult?>(null) }
    var restReview by remember { mutableStateOf<StoredPluginVersion?>(null) }
    var restApproved by remember(restReview) { mutableStateOf(false) }
    var restOutput by remember { mutableStateOf<RestJsonResult?>(null) }
    var restError by remember { mutableStateOf("") }
    LaunchedEffect(versions) {
        val reviewed = restReview
        if (reviewed != null && reviewed !in versions) {
            restReview = null
            restOutput = null
            restError = ""
        }
    }
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            preview = null
            error = ""
            scope.launch {
                try {
                    val imported = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val bytes = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(4096)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                require(bytes.size() + n <= 16384)
                                bytes.write(buffer, 0, n)
                            }
                            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
                        } ?: throw IllegalStateException("Cannot open manifest")
                    }
                    raw = imported
                    preview = PluginManifest.parse(imported)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = "Cannot import manifest: invalid JSON, UTF-8 or size above 16 KiB." }
                finally { importing = false }
            }
        }
    }
    val workIdle = PluginWorkPolicy.idle(localToolBusy, discoveryBusy, importing, saving, historyBusy)
    val canStart = workIdle && !executing && resourcePause == null
    AlertDialog(onDismissRequest = { if (workIdle && !executing) onClose() }, title = { Text("Plugin Hub preview") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (resourcePause != null) Text("New plugin tasks paused. $resourcePause", color = MaterialTheme.colorScheme.error)
                OfflineToolsSection(onPrepareChat, available = canStart, installedRecipes = saved,
                    onToolBusyChanged = { localToolBusy = it },
                    onSaveResult = if (historyReady && history.size < 20) ({ text -> saveResult("Offline tool", text) }) else null)
                if (localToolBusy) Text("Offline tool running; remote plugin operations are paused until it finishes or is cancelled.", style = MaterialTheme.typography.bodySmall)
                Text("Import or paste a plugin JSON manifest. Supported offline recipes can be loaded into the tool editor. MCP configuration packages can fill the server address for review. REST packages support an explicitly approved JSON GET. Other manifests are metadata only.")
                TextButton(enabled = canStart, onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text(if (importing) "Reading…" else "Import manifest file") }
                OutlinedTextField(enabled = !importing && !localToolBusy && !discoveryBusy, value = raw, onValueChange = {
                    raw = it.take(16385)
                    preview = null
                    error = ""
                }, label = { Text("Manifest JSON") }, modifier = Modifier.fillMaxWidth(), maxLines = 6)
                Button(enabled = canStart && raw.isNotBlank(), onClick = {
                    preview = null
                    error = ""
                    try { preview = PluginManifest.parse(raw) }
                    catch (_: Exception) { error = "Invalid or unsupported plugin manifest." }
                }) { Text("Validate manifest") }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                if (versionStatus.isNotBlank()) Text(versionStatus, style = MaterialTheme.typography.bodySmall)
                preview?.let {
                    Text(it.descriptor.displayName + " · " + it.version)
                    Text(it.descriptor.id)
                    Text(it.description)
                    Text("Requested permissions: " + it.descriptor.permissions.joinToString().ifEmpty { "None" })
                    val recipe = it.offlineRecipe
                    if (recipe != null) {
                        Text("Offline recipe · " + recipe.steps.joinToString(" → ") { step -> step.label })
                        Text("Uses built-in operations only. Saving does not run it.")
                    } else if (it.mcpEndpoint != null) {
                        Text("MCP configuration · " + it.mcpEndpoint)
                        Text("Saving this address does not connect to it or grant network permission.")
                    } else if (it.restEndpoint != null) {
                        Text("REST JSON GET · " + it.restEndpoint)
                        Text("Saving does not connect. The fixed destination requires separate approval.")
                    } else Text("No permissions granted. Execution unavailable.")
                    val id = it.descriptor.id
                    Button(enabled = storageReady && !saving && !importing && !localToolBusy && !discoveryBusy, onClick = { changeSaved(id, raw) }) {
                        val exists = saved.any { entry -> entry.descriptor.id == id }
                        Text(if (recipe != null) {
                            if (exists) "Replace saved recipe plugin" else "Save recipe plugin"
                        } else if (it.mcpEndpoint != null) {
                            if (exists) "Replace MCP configuration" else "Save MCP configuration"
                        } else if (it.restEndpoint != null) {
                            if (exists) "Replace REST configuration" else "Save REST configuration"
                        } else if (exists) "Replace saved metadata" else "Save metadata")
                    }
                }
                HorizontalDivider()
                Text("MCP server discovery", style = MaterialTheme.typography.titleMedium)
                if (!networkAllowed) Text("Offline-only mode: remote MCP calls are disabled; built-in tools and saved results remain available.", color = MaterialTheme.colorScheme.error)
                Text("Connect to a trusted HTTPS server. Discovery only sends initialization and catalog listing requests. Approved read-only calls send the exact reviewed arguments to the server.")
                OutlinedTextField(value = endpoint, onValueChange = {
                    endpoint = it.take(2048)
                    bearerToken = ""
                    discoveryResult = null
                    discoveryError = ""
                }, enabled = !discoveryBusy && !localToolBusy, label = { Text("HTTPS MCP endpoint") }, singleLine = true)
                TextButton(enabled = !discoveryBusy && !localToolBusy && endpoint.isNotBlank() && servers.size < 16 && endpoint !in servers, onClick = {
                    try {
                        McpDiscovery(endpoint)
                        saveServers(servers + endpoint)
                        discoveryError = ""
                    } catch (_: Exception) { discoveryError = "Enter a valid HTTPS endpoint without credentials or query parameters." }
                }) { Text("Save server") }
                servers.sorted().forEach { server ->
                    Text(server, style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(enabled = !discoveryBusy && !localToolBusy, onClick = {
                            endpoint = server
                            bearerToken = ""
                            discoveryResult = null
                            discoveryError = ""
                        }) { Text("Select") }
                        TextButton(enabled = !discoveryBusy && !localToolBusy, onClick = { saveServers(servers - server) }) { Text("Remove") }
                    }
                }
                OutlinedTextField(value = bearerToken, onValueChange = { bearerToken = it.take(8192); discoveryResult = null },
                    enabled = !discoveryBusy && !localToolBusy, label = { Text("Optional access token") }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                Text("Token is kept in memory only and cleared when switching servers.")
                Text("MCP session resource budget", style = MaterialTheme.typography.titleSmall)
                McpResourceProfile.entries.forEach { profile ->
                    Row {
                        RadioButton(selected = resourceProfile == profile, enabled = workIdle && !executing, onClick = {
                            resourceProfile = profile
                            resourcePrefs.edit().putString("mcp_profile", profile.name).apply()
                            mcpUsage = null
                        })
                        Text("${profile.label}: ${profile.posts} POSTs · ${profile.responseBytes / 1048576} MiB response · ${profile.seconds}s cooperative deadline", modifier = Modifier.padding(top = 12.dp))
                    }
                }
                Text("Limits cover one discovery or approved MCP session, including revalidation. Session-close cleanup is separate. Reducing limits can stop large catalogs.", style = MaterialTheme.typography.bodySmall)
                mcpUsage?.let { Text(it.summary(), style = MaterialTheme.typography.bodySmall) }
                Button(enabled = networkAllowed && canStart && endpoint.startsWith("https://"), onClick = {
                    val target = endpoint
                    val token = bearerToken
                    discoveryBusy = true
                    discoveryResult = null
                    discoveryError = ""
                    mcpJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                        try {
                            discoveryResult = runMcp(target, token) { it.discover() }
                            if (target in servers) serverPrefs.edit().putString("last_endpoint", target).apply()
                        } catch (e: CancellationException) { throw e }
                        catch (e: PluginResourceStop) { discoveryError = "Plugin stopped. ${e.message}" }
                        catch (_: Exception) { discoveryError = "Discovery failed. Check HTTPS endpoint and JSON MCP compatibility." }
                        finally { discoveryBusy = false }
                    }
                }) { Text(if (executing) "Approved request in progress…" else if (discoveryBusy) "Connecting…" else "Discover server") }
                if (discoveryBusy) TextButton(onClick = {
                    mcpJob?.cancel()
                    discoveryError = "Cancellation requested. A dispatched server request may already have completed."
                }) { Text("Cancel remote request") }
                if (discoveryError.isNotEmpty()) Text(discoveryError, color = MaterialTheme.colorScheme.error)
                discoveryResult?.let { result ->
                    val tools = result.getJSONArray("tools")
                    Text("Discovered tools: " + tools.length())
                    OutlinedTextField(toolGoal, { toolGoal = it.take(200); recommendations = null },
                        label = { Text("What tool task do you need?") }, enabled = !discoveryBusy && !localToolBusy, maxLines = 2)
                    TextButton(enabled = !discoveryBusy && !localToolBusy && toolGoal.isNotBlank(), onClick = {
                        recommendations = McpToolMatcher.recommend(toolGoal, tools)
                    }) { Text("Recommend matching tools") }
                    recommendations?.let { choices ->
                        if (choices.isEmpty()) Text("No matching tools with all required read-only hints.")
                        else {
                            choices.forEach { choice -> Text("${choice.name} · matched: ${choice.matchedTerms.joinToString()}", style = MaterialTheme.typography.bodySmall) }
                            Text("Recommendations use untrusted server metadata; nothing is executed or approved.", style = MaterialTheme.typography.bodySmall)
                            TextButton(enabled = !discoveryBusy && !localToolBusy, onClick = { selectedTools = choices.map { it.index }.toSet() }) { Text("Select recommended tools for review") }
                        }
                    }
                    val selectContext: (String, org.json.JSONObject) -> Unit = { kind, item ->
                        contextKind = kind
                        contextItem = item
                        contextReview = null
                        contextApproved = false
                        contextResult = null
                        discoveryError = ""
                    }
                    McpCatalogPreview(result, "resources", "Resources", "uri", !discoveryBusy && !localToolBusy, selectContext)
                    McpCatalogPreview(result, "resourceTemplates", "Resource templates", "uriTemplate", !discoveryBusy && !localToolBusy, selectContext)
                    McpCatalogPreview(result, "prompts", "Prompts", enabled = !discoveryBusy && !localToolBusy, onSelect = selectContext)
                    contextItem?.let { item ->
                        Text("Selected context: " + item.optString("name").take(128), style = MaterialTheme.typography.titleSmall)
                        if (contextKind == "resourceTemplates") {
                            Text(item.optString("uriTemplate").take(4096))
                            Text("Supported templates use named variables as complete path segments. Values may contain letters, digits, hyphens, underscores, periods or tildes. Other URI template forms are not supported.")
                        }
                        if (contextKind == "prompts" || contextKind == "resourceTemplates") OutlinedTextField(
                            enabled = !discoveryBusy && !localToolBusy, value = contextArgs,
                            onValueChange = { contextArgs = it.take(8192) },
                            label = { Text("Arguments (JSON object of strings)") }, maxLines = 4
                        )
                        TextButton(enabled = !discoveryBusy && !localToolBusy, onClick = {
                            try {
                                contextResult = null
                                contextApproved = false
                                contextReview = McpContextReview.prepare(java.net.URL(endpoint).toExternalForm(), contextKind, item, contextArgs)
                                discoveryError = ""
                            } catch (_: Exception) {
                                contextReview = null
                                discoveryError = "Invalid or unsupported context metadata or arguments."
                            }
                        }) { Text("Review context request") }
                    }
                    contextReview?.let { review ->
                        Text("Exact context request (sent only on approval)")
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(review.preview(), style = MaterialTheme.typography.bodySmall)
                        }
                        Row {
                            Checkbox(checked = contextApproved, enabled = !discoveryBusy && !localToolBusy, onCheckedChange = { contextApproved = it })
                            Text("I trust this server and approve this context request.")
                        }
                        Button(enabled = networkAllowed && canStart && contextApproved, onClick = {
                            val target = endpoint
                            val token = bearerToken
                            contextApproved = false
                            contextReview = null
                            contextResult = null
                            discoveryError = ""
                            discoveryBusy = true
                            executing = true
                            mcpJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                try {
                                    contextResult = runMcp(target, token) { it.fetchReviewedContext(review) }
                                } catch (e: CancellationException) { throw e }
                                catch (e: PluginResourceStop) { discoveryError = "Plugin stopped. ${e.message}" }
                                catch (_: Exception) { discoveryError = "Context retrieval failed. Review metadata and try again if appropriate." }
                                finally {
                                    discoveryBusy = false
                                    executing = false
                                }
                            }
                        }) { Text("Retrieve approved context once") }
                    }
                    contextResult?.let { output ->
                        Text("Retrieved context (untrusted text)", style = MaterialTheme.typography.titleSmall)
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(output.text.ifBlank { "(No text returned)" }, style = MaterialTheme.typography.bodySmall)
                        }
                        if (output.omitted) Text("Some content was omitted or truncated.")
                        TextButton(enabled = !discoveryBusy && !localToolBusy && historyReady && !historyBusy && history.size < 20 && output.text.isNotBlank(), onClick = { saveResult("MCP context", output.text) }) { Text("Save context privately") }
                        if (onPrepareChat != null) TextButton(enabled = !discoveryBusy && !localToolBusy, onClick = { onPrepareChat(output.chatDraft()) }) {
                            Text("Add context to chat draft")
                        }
                    }
                    result.optJSONArray("catalogWarnings")?.let { warnings ->
                        for (i in 0 until warnings.length()) Text(warnings.getString(i), color = MaterialTheme.colorScheme.error)
                    }
                    for (i in 0 until tools.length()) {
                        val tool = tools.optJSONObject(i) ?: continue
                        Row {
                            Checkbox(checked = i in selectedTools, enabled = !discoveryBusy && !localToolBusy && (i in selectedTools || selectedTools.size < 16),
                                onCheckedChange = { checked -> selectedTools = if (checked) selectedTools + i else selectedTools - i })
                            Text(tool.optString("name").take(128))
                        }
                        Text(tool.optString("description").take(500), style = MaterialTheme.typography.bodySmall)
                    }
                    if (result.has("nextCursor")) Text("Discovery reached the page limit; more tools may exist.")
                    Button(enabled = !discoveryBusy && !localToolBusy && selectedTools.isNotEmpty(), onClick = {
                        try {
                            promptPreview = McpAiProposal.instruction(selectedTools.sorted().map { tools.getJSONObject(it) })
                            if (endpoint in servers) serverPrefs.edit().putString("last_tool_endpoint", endpoint)
                                .putStringSet("last_tool_names", selectedTools.map { tools.getJSONObject(it).getString("name") }.toSet()).apply()
                            discoveryError = ""
                        } catch (_: Exception) { discoveryError = "Selected tool metadata is invalid or too large." }
                    }) { Text("Preview AI tool instructions") }
                    if (promptPreview.isNotEmpty()) {
                        Text("Review only. Nothing is sent to an AI provider.")
                        Text(promptPreview, style = MaterialTheme.typography.bodySmall)
                        if (onPrepareChat != null) TextButton(enabled = !discoveryBusy && !localToolBusy, onClick = { onPrepareChat(promptPreview) }) { Text("Add instructions to chat draft") }
                    }
                    if (!latestAssistantReply.isNullOrBlank()) TextButton(enabled = !discoveryBusy && !localToolBusy && selectedTools.isNotEmpty(), onClick = {
                        val reply = latestAssistantReply.orEmpty()
                        proposalText = reply.takeIf { it.length <= 65536 }.orEmpty()
                        discoveryError = if (reply.length > 65536) "Proposal too long. Request a smaller response." else ""
                    }) { Text("Use latest AI reply as proposal") }
                    Text("Paste one JSON proposal in name/arguments, OpenAI function tool call, or Gemini functionCall format. Inspect the converted arguments before approval.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(enabled = !discoveryBusy && !localToolBusy, value = proposalText, onValueChange = {
                        proposalText = it.takeIf { value -> value.length <= 65536 }.orEmpty()
                        discoveryError = if (it.length > 65536) "Proposal too long. Paste a smaller request." else ""
                    },
                        label = { Text("Paste AI tool proposal") }, maxLines = 5)
                    TextButton(enabled = !discoveryBusy && !localToolBusy && selectedTools.isNotEmpty() && proposalText.isNotBlank(), onClick = {
                        try {
                            val names = selectedTools.map { tools.getJSONObject(it).getString("name") }.toSet()
                            val proposal = McpAiProposal.fromReply(proposalText, names)
                                ?: throw IllegalArgumentException("Invalid proposal")
                            toolResult = null
                            trustedApproval = false
                            reviewText = McpDiscovery(endpoint).prepareReview(proposal, result).toString(2)
                            discoveryError = ""
                        } catch (_: Exception) {
                            reviewText = ""
                            discoveryError = "Invalid proposal or ambiguous tool. Check the selected tools."
                        }
                    }) { Text("Review tool request") }
                    if (reviewText.isNotEmpty()) {
                        Text("Exact request and server-declared metadata", style = MaterialTheme.typography.titleSmall)
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(reviewText, style = MaterialTheme.typography.bodySmall)
                        }
                        val eligible = runCatching { McpReview.isEligible(org.json.JSONObject(reviewText)) }.getOrDefault(false)
                        if (eligible) {
                            Text("Preview supports only server-declared read-only, non-destructive, closed-world tools. These hints are not a guarantee. Only approve a server and arguments you trust; do not send secrets.")
                            Row {
                                Checkbox(checked = trustedApproval, enabled = !discoveryBusy && !localToolBusy,
                                    onCheckedChange = { trustedApproval = it })
                                Text("I trust this server and approve exactly these arguments.")
                            }
                            Button(enabled = networkAllowed && canStart && trustedApproval, onClick = {
                                val reviewed = org.json.JSONObject(reviewText)
                                val names = selectedTools.map { tools.getJSONObject(it).getString("name") }.toSet()
                                val proposal = McpAiProposal.fromReply(proposalText, names)
                                if (proposal != null) {
                                    val target = endpoint
                                    val token = bearerToken
                                    // Consume approval before dispatch. Never retry implicitly.
                                    trustedApproval = false
                                    reviewText = ""
                                    toolResult = null
                                    discoveryError = ""
                                    discoveryBusy = true
                                    executing = true
                                    mcpJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                        try {
                                            toolResult = runMcp(target, token) { it.executeReviewedReadOnly(proposal, reviewed) }
                                        } catch (e: CancellationException) { throw e }
                                        catch (e: PluginResourceStop) {
                                            discoveryError = "Plugin stopped. ${e.message} The server may have processed the call. Check before retrying."
                                        }
                                        catch (_: Exception) {
                                            discoveryError = "Tool call not completed or result unavailable. The server may already have processed it. Review again before retrying."
                                        } finally {
                                            executing = false
                                            discoveryBusy = false
                                        }
                                    }
                                }
                            }) { Text("Run approved read-only tool once") }
                        } else Text("Execution disabled: this tool does not explicitly declare all three required safety hints.")
                    }
                    toolResult?.let { output ->
                        Text(if (output.failed) "Tool reported an error" else "Tool result", style = MaterialTheme.typography.titleSmall)
                        Text("Untrusted server output")
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(output.text.ifBlank { "(No text returned)" }, style = MaterialTheme.typography.bodySmall)
                        }
                        if (output.omitted) Text("Some content was omitted or truncated.")
                        TextButton(enabled = !discoveryBusy && !localToolBusy && historyReady && !historyBusy && history.size < 20 && output.text.isNotBlank(), onClick = { saveResult("MCP tool", output.text) }) { Text("Save result privately") }
                        if (onPrepareChat != null) TextButton(enabled = !discoveryBusy && !localToolBusy, onClick = {
                            onPrepareChat(output.chatDraft())
                        }) { Text("Add result to chat draft") }
                    }
                }
                HorizontalDivider()
                Text("Saved tool results (${history.size}/20)", style = MaterialTheme.typography.titleSmall)
                Text("Only results you explicitly save are retained as private text. They may contain sensitive information; review before sharing. Credentials are not stored as separate fields.", style = MaterialTheme.typography.bodySmall)
                if (historyStatus.isNotBlank()) Text(historyStatus, style = MaterialTheme.typography.bodySmall)
                var showHistory by remember { mutableStateOf(false) }
                TextButton(onClick = { showHistory = !showHistory }) { Text(if (showHistory) "Hide saved results" else "Show saved results") }
                if (showHistory) history.asReversed().forEach { item ->
                    Text(item.kind)
                    Text(item.text.take(300), style = MaterialTheme.typography.bodySmall)
                    if (onPrepareChat != null) TextButton(enabled = !historyBusy && !discoveryBusy && !localToolBusy, onClick = {
                        onPrepareChat("Saved tool result (${item.kind}, untrusted data):\n" + item.text)
                    }) { Text("Add saved result to draft") }
                    TextButton(enabled = !historyBusy && !discoveryBusy && !localToolBusy, onClick = { removeResult(item.id) }) { Text("Remove saved result") }
                }
                HorizontalDivider()
                Text("Saved plugins and metadata (${saved.size}/32)")
                Text("Replacing a manifest keeps one previous copy. Restoring a version never grants permissions or connects to a server.", style = MaterialTheme.typography.bodySmall)
                if (versionStatus.isNotBlank()) Text(versionStatus, style = MaterialTheme.typography.bodySmall)
                versions.forEach { record ->
                    val entry = record.active
                    Text(entry.descriptor.displayName + " · " + entry.version)
                    Text("Requested: " + entry.descriptor.permissions.joinToString().ifEmpty { "None" })
                    entry.offlineRecipe?.let { Text("Offline operations: " + it.steps.joinToString(" → ") { step -> step.label }) }
                    entry.mcpEndpoint?.let { address ->
                        Text(address, style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = canStart, onClick = { selectEndpoint(address) }) { Text("Use address in MCP discovery") }
                        Text("No connection until you choose Discover server above.", style = MaterialTheme.typography.bodySmall)
                    }
                    entry.restEndpoint?.let { address ->
                        Text("REST JSON GET: $address", style = MaterialTheme.typography.bodySmall)
                        if (!networkAllowed) Text("Offline-only mode blocks this request.", style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = networkAllowed && canStart, onClick = {
                            restReview = record
                            restApproved = false
                            restOutput = null
                            restError = ""
                        }) { Text("Review REST request") }
                        if (restReview == record) {
                            Text("GET $address")
                            Text("This contacts the displayed server. No chat, attachments, app credentials or request body are sent. A server may still have side effects; only use trusted read-only resources.",
                                style = MaterialTheme.typography.bodySmall)
                            Row {
                                Checkbox(checked = restApproved, enabled = canStart, onCheckedChange = { restApproved = it })
                                Text("I trust this destination and approve one request.")
                            }
                            Button(enabled = networkAllowed && canStart && restApproved, onClick = {
                                restApproved = false
                                restOutput = null
                                restError = ""
                                discoveryBusy = true
                                executing = true
                                mcpJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                    try {
                                        restOutput = runInterruptible(Dispatchers.IO) {
                                            check(readSaved().any { it == record }) { "Saved manifest changed; review again" }
                                            RestJsonPlugin.fetch(address, networkAllowed) { livePause.value }
                                        }
                                    } catch (e: CancellationException) { throw e }
                                    catch (e: PluginResourceStop) { restError = "REST stopped. ${e.message}" }
                                    catch (_: Exception) { restError = "REST request failed or returned unsupported JSON. Check the destination before retrying." }
                                    finally { discoveryBusy = false; executing = false }
                                }
                            }) { Text("Retrieve approved JSON once") }
                            if (discoveryBusy) TextButton(onClick = { mcpJob?.cancel(); restError = "Cancellation requested; the server may already have processed the request." }) { Text("Cancel request") }
                            if (restError.isNotBlank()) Text(restError, color = MaterialTheme.colorScheme.error)
                            restOutput?.let { output ->
                                Text("REST result (untrusted preview)")
                                androidx.compose.foundation.text.selection.SelectionContainer {
                                    Text(output.preview, style = MaterialTheme.typography.bodySmall)
                                }
                                if (output.shortened) Text("Response preview shortened.")
                                TextButton(enabled = canStart && historyReady && history.size < 20, onClick = { saveResult("REST JSON", output.preview) }) { Text("Save result privately") }
                                if (onPrepareChat != null) TextButton(enabled = canStart, onClick = { onPrepareChat(output.chatDraft()) }) { Text("Add REST result to chat draft") }
                            }
                        }
                    }
                    record.previous?.let { prior ->
                        Text("Previous saved version: " + prior.version, style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = storageReady && canStart, onClick = { rollbackReview = record }) { Text("Review previous version") }
                        if (rollbackReview == record) {
                            Text("Restore ${prior.descriptor.displayName} · ${prior.version}?")
                            Text(prior.description.take(500))
                            Text("Requested permissions: " + prior.descriptor.permissions.joinToString().ifEmpty { "None" })
                            prior.mcpEndpoint?.let { Text("Saved endpoint: $it") }
                            prior.restEndpoint?.let { Text("Saved REST endpoint: $it") }
                            prior.offlineRecipe?.let { Text("Offline operations: " + it.steps.joinToString(" → ") { step -> step.label }) }
                            Text("This swaps the two saved manifests. No plugin will run; manually selected server addresses and working recipes are unchanged.",
                                style = MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton(enabled = canStart, onClick = {
                                    changeVersions("Previous manifest restored. Re-select it before use.") { PluginVersionCatalog.swap(it, record) }
                                }) { Text("Restore version") }
                                TextButton(onClick = { rollbackReview = null }) { Text("Cancel") }
                            }
                        }
                    }
                    TextButton(enabled = storageReady && !saving && !localToolBusy && !discoveryBusy, onClick = { changeSaved(entry.descriptor.id, null) }) { Text(if (entry.offlineRecipe != null || entry.mcpEndpoint != null || entry.restEndpoint != null) "Remove plugin" else "Remove metadata") }
                }
            }
        }, confirmButton = { TextButton(enabled = workIdle && !executing, onClick = onClose) { Text("Close") } })
}

/** Metadata only; URI strings are displayed, never opened or fetched automatically. */
@Composable
private fun McpCatalogPreview(catalog: org.json.JSONObject, key: String, title: String, uriKey: String? = null,
    enabled: Boolean = true, onSelect: ((String, org.json.JSONObject) -> Unit)? = null) {
    val entries = catalog.optJSONArray(key) ?: return
    var visible by remember(catalog, key) { mutableStateOf(0) }
    Text("$title: ${entries.length()}", style = MaterialTheme.typography.titleSmall)
    if (entries.length() > 0) {
        TextButton(onClick = { visible = if (visible == 0) minOf(10, entries.length()) else 0 }) {
            Text(if (visible == 0) "Show $title" else "Hide $title")
        }
    }
    for (i in 0 until minOf(visible, entries.length())) {
        val item = entries.optJSONObject(i) ?: continue
        Text(item.optString("name").take(128).ifBlank { "(Unnamed item)" })
        if (uriKey != null) Text(item.optString(uriKey).take(300), style = MaterialTheme.typography.bodySmall)
        val description = item.optString("description").take(500)
        if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall)
        if (onSelect != null) TextButton(enabled = enabled, onClick = { onSelect(key, item) }) { Text("Select for review") }
        if (key == "prompts") {
            item.optJSONArray("arguments")?.let { args ->
                for (j in 0 until minOf(args.length(), 16)) {
                    val arg = args.optJSONObject(j) ?: continue
                    Text(arg.optString("name").take(128) + if (arg.optBoolean("required")) " (required)" else "",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (visible > 0 && visible < entries.length()) {
        TextButton(onClick = { visible = minOf(visible + 10, entries.length()) }) { Text("Show 10 more") }
    }
    if (visible > 0) Text("Catalog metadata only; selecting an item does not retrieve contents.", style = MaterialTheme.typography.bodySmall)
}
