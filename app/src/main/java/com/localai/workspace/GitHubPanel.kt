package com.localai.workspace

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GitHubPanel(onClose: () -> Unit, onAsk: (GitHubFile) -> Unit, latestAssistantReply: String?) {
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences("github_workspace", Context.MODE_PRIVATE) }
    val keys = remember { ApiKeyStore(context) }
    val scope = rememberCoroutineScope()
    var repository by remember { mutableStateOf(prefs.getString("repository", "").orEmpty()) }
    var branch by remember { mutableStateOf(prefs.getString("branch", "main").orEmpty()) }
    var token by remember { mutableStateOf("") }
    var path by remember { mutableStateOf(prefs.getString("path", "").orEmpty()) }
    var directory by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf(emptyList<GitHubEntry>()) }
    var file by remember { mutableStateOf<GitHubFile?>(null) }
    var editor by remember { mutableStateOf("") }
    var commitMessage by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("Reading saved GitHub settings…") }
    var confirmPush by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var stageReplacement by remember { mutableStateOf<String?>(null) }
    val dirty = file?.let { it.sha == null || it.text != editor } ?: false
    val target = runCatching { GitHubTarget(repository.trim(), branch.trim()) }.getOrNull()
    fun api(credential: String) = GitHubRepository(GitHubHttpsTransport(credential.trim().takeIf { it.isNotEmpty() }))
    fun reset() { file = null; editor = ""; entries = emptyList(); directory = ""; path = "" }
    fun request(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "GitHub request failed" }
            finally { busy = false }
        }
    }
    fun rememberTarget(value: GitHubTarget) {
        prefs.edit().putString("repository", value.repository).putString("branch", value.branch).apply()
    }
    fun browse(dir: String) {
        val selected = target ?: return
        if (dirty) return
        val credential = token
        request {
            status = "Pulling directory…"
            val result = withContext(Dispatchers.IO) { api(credential).list(selected, dir) }
            directory = dir; entries = result; rememberTarget(selected)
            status = "${result.size} entries · ${dir.ifEmpty { "/" }}"
        }
    }
    fun pull(selectedPath: String) {
        val selected = target ?: return
        if (dirty) return
        val credential = token
        request {
            status = "Pulling file…"
            val result = withContext(Dispatchers.IO) { api(credential).pull(selected, selectedPath) }
            file = result; path = result.path; editor = result.text; commitMessage = ""
            prefs.edit().putString("path", result.path).apply()
            rememberTarget(selected)
            status = "Pulled ${result.path} · ${result.sha?.take(8)}"
        }
    }
    fun close() {
        if (!busy) {
            if (dirty) confirmClose = true else onClose()
        }
    }
    LaunchedEffect(Unit) {
        try {
            token = withContext(Dispatchers.IO) { keys.readGitHubToken().orEmpty() }
            status = "Choose a repository and branch"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "Could not read saved token; enter a new one" }
        finally { busy = false }
    }

    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text("Discard uncommitted edits?") },
        text = { Text("The changes are only in this editor and will be lost.") },
        confirmButton = { TextButton(onClick = { confirmClose = false; onClose() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Keep editing") } }
    )

    stageReplacement?.let { proposed ->
        AlertDialog(onDismissRequest = { stageReplacement = null },
            title = { Text("Stage AI code as full file replacement?") },
            text = { Text("This replaces only the editor content. It does not commit or upload anything. Review the entire replacement before pushing.") },
            confirmButton = { TextButton(onClick = {
                editor = proposed; stageReplacement = null; status = "AI replacement staged for review"
            }) { Text("Stage replacement") } },
            dismissButton = { TextButton(onClick = { stageReplacement = null }) { Text("Cancel") } }
        )
    }

    if (confirmPush) {
        val selected = file
        if (selected != null) AlertDialog(
            onDismissRequest = { confirmPush = false },
            title = { Text("Commit and push to GitHub?") },
            text = { Text("${selected.target.repository} · ${selected.target.branch}\n${selected.path}\n\n$commitMessage\n\nOnly the text in this editor will be uploaded. This creates a remote commit.") },
            confirmButton = { TextButton(onClick = {
                confirmPush = false
                val credential = token
                val contents = editor
                val message = commitMessage
                request {
                    status = "Pushing commit…"
                    val result = withContext(Dispatchers.IO) { api(credential).push(selected, contents, message) }
                    file = result.file; editor = result.file.text; commitMessage = ""
                    status = "Pushed commit ${result.sha.take(10)}"
                }
            }) { Text("Push commit") } },
            dismissButton = { TextButton(onClick = { confirmPush = false }) { Text("Cancel") } }
        )
    }

    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Column(Modifier.heightIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("GitHub", style = MaterialTheme.typography.headlineSmall)
                    TextButton(enabled = !busy, onClick = { close() }) { Text("Close") }
                }
                OutlinedTextField(repository, { repository = it; reset() }, label = { Text("Owner/repository") },
                    enabled = !busy && !dirty, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(branch, { branch = it; reset() }, label = { Text("Branch") },
                    enabled = !busy && !dirty, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(token, { token = it }, label = { Text("GitHub access token") },
                    visualTransformation = PasswordVisualTransformation(), enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row {
                    TextButton(enabled = !busy && token.isNotBlank(), onClick = {
                        val entered = token.trim()
                        request { withContext(Dispatchers.IO) { keys.saveGitHubToken(entered) }; status = "Token saved encrypted on this device" }
                    }) { Text("Save token") }
                    TextButton(enabled = !busy, onClick = {
                        request { withContext(Dispatchers.IO) { keys.removeGitHubToken() }; token = ""; status = "Saved token removed" }
                    }) { Text("Forget token") }
                }
                Text("Public pulls can work without a token. Push requires write permission. Text files up to 256 KiB.", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Row {
                    Button(enabled = target != null && !dirty && !busy, onClick = { browse("") }) { Text("Browse repository") }
                    TextButton(enabled = target != null && !dirty && !busy && directory.isNotEmpty(),
                        onClick = { browse(directory.substringBeforeLast('/', "")) }) { Text("Up") }
                }
                if (entries.isNotEmpty()) {
                    Text(directory.ifEmpty { "/" }, style = MaterialTheme.typography.labelLarge)
                    Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                        entries.forEach { entry ->
                            TextButton(enabled = !busy && !dirty, onClick = { if (entry.directory) browse(entry.path) else pull(entry.path) }) {
                                Text(if (entry.directory) "${entry.name}/" else entry.name)
                            }
                        }
                    }
                }
                OutlinedTextField(path, { path = it; if (file?.path != it) { file = null; editor = ""; commitMessage = "" } }, label = { Text("File path") }, enabled = !busy && !dirty,
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Row {
                    Button(enabled = target != null && path.isNotBlank() && !busy && !dirty,
                        onClick = { pull(path.trim()) }) { Text("Pull file") }
                    TextButton(enabled = target != null && path.isNotBlank() && !busy && !dirty, onClick = {
                        val selected = target
                        if (selected != null) {
                            val newPath = path.trim()
                            try {
                                validateGitHubPath(newPath)
                                file = GitHubFile(selected, newPath, null, "")
                                editor = ""; commitMessage = ""
                                status = "New file · not pushed"
                            } catch (e: Exception) { status = e.message ?: "Invalid path" }
                        }
                    }) { Text("New file") }
                }
                file?.let { selected ->
                    Text("Editing ${selected.path}", style = MaterialTheme.typography.titleMedium)
                    TextButton(enabled = !dirty && !busy, onClick = { onAsk(selected) }) { Text("Ask AI about this file") }
                    TextButton(enabled = !dirty && !busy && latestAssistantReply != null, onClick = {
                        val proposed = latestAssistantReply?.let { githubReplacementFromReply(it) }
                        if (proposed == null) status = "The latest AI reply must contain one complete fenced code block"
                        else stageReplacement = proposed
                    }) { Text("Stage latest AI code") }
                    OutlinedTextField(editor, { editor = it }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        minLines = 4, maxLines = 12, label = { Text("File contents") })
                    OutlinedTextField(commitMessage, { commitMessage = it }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Commit message") }, singleLine = true)
                    Row {
                        Button(enabled = dirty && !busy && token.isNotBlank() && commitMessage.isNotBlank(),
                            onClick = { confirmPush = true }) { Text("Commit & push") }
                        TextButton(enabled = dirty && !busy, onClick = {
                            if (selected.sha == null) { file = null; editor = "" } else editor = selected.text
                            commitMessage = ""; status = "Local edits discarded"
                        }) { Text("Discard edits") }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
