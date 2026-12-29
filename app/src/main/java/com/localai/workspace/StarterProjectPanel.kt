package com.localai.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StarterProjectPanel(visible: Boolean, onClose: () -> Unit, latestAssistantReply: String? = null, onPrepareChat: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(StarterKind.TASKS) }
    var goal by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<List<StarterFile>?>(null) }
    var pendingExport by remember { mutableStateOf<List<StarterFile>?>(null) }
    var aiPreview by remember { mutableStateOf<List<StarterFile>?>(null) }
    var selectedFile by remember { mutableStateOf<String?>(null) }
    var aiExport by remember { mutableStateOf(false) }
    var inspection by remember { mutableStateOf<List<String>?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val files = pendingExport
        pendingExport = null
        if (uri != null && files != null && !busy) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                            if (aiExport) AiSourceProject.writeZip(files, it) else StarterProject.writeZip(files, it)
                        }
                    }
                    status = "Source project ZIP exported"
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Could not export project ZIP" }
                finally { busy = false }
            }
        }
    }

    if (visible) AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Create a starter project") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Create working HTML/CSS/JavaScript source locally. The ZIP is not an APK and will not be executed or uploaded automatically.")
                OutlinedTextField(title, { title = it.take(80); preview = null }, label = { Text("Project name") }, enabled = !busy, singleLine = true)
                StarterKind.entries.forEach { item ->
                    Row {
                        RadioButton(selected = kind == item, enabled = !busy, onClick = { kind = item; preview = null })
                        Text(item.label, modifier = Modifier.padding(top = 12.dp))
                    }
                }
                Button(enabled = !busy && title.isNotBlank(), onClick = {
                    try { preview = StarterProject.create(title, kind); status = "Generated 4 source files" }
                    catch (_: Exception) { status = "Invalid project name"; preview = null }
                }) { Text("Generate source project") }
                preview?.let { files ->
                    files.forEach { Text("${it.path} · ${it.content.toByteArray(Charsets.UTF_8).size} bytes") }
                    TextButton(enabled = !busy, onClick = { aiExport = false; pendingExport = files; export.launch("local-ai-starter.zip") }) { Text("Export project ZIP") }
                }
                HorizontalDivider()
                Text("Plan customised features with AI")
                OutlinedTextField(goal, { goal = it.take(2000) }, label = { Text("What should the app do?") }, enabled = !busy, minLines = 2, maxLines = 4)
                TextButton(enabled = !busy && title.isNotBlank() && goal.isNotBlank(), onClick = {
                    onPrepareChat("Plan a small offline-first web project named '${title.trim()}', based on a ${kind.label} starter. Requirements: $goal\nReturn a file-by-file implementation plan, test checklist, and suggested changes. Do not claim any build or test was run. Do not request credentials.")
                }) { Text("Prepare AI project plan") }
                TextButton(enabled = !busy && title.isNotBlank() && goal.isNotBlank(), onClick = {
                    onPrepareChat("Generate a small source-only project named '${title.trim()}' for this requirement: $goal. Return one JSON object with version 1 and files, each containing path and content strings. Use at most 16 relative text files, each at most 32 KiB, total at most 128 KiB. No credentials, binaries, executable workflows, or automatic publishing. Output only JSON. Do not claim it is built or tested.")
                }) { Text("Ask AI for a custom source project") }
                TextButton(enabled = !busy && !latestAssistantReply.isNullOrBlank(), onClick = {
                    try {
                        aiPreview = AiSourceProject.parse(latestAssistantReply.orEmpty())
                        selectedFile = null
                        inspection = null
                        status = "AI source validated for path and size only. Review code; it has not been built or executed."
                    } catch (_: Exception) {
                        aiPreview = null
                        inspection = null
                        status = "Latest AI response is not a supported bounded source project."
                    }
                }) { Text("Review latest AI-generated project") }
                aiPreview?.let { files ->
                    files.forEach { file ->
                        TextButton(enabled = !busy, onClick = { selectedFile = if (selectedFile == file.path) null else file.path }) {
                            Text("${file.path} · ${file.content.toByteArray(Charsets.UTF_8).size} bytes")
                        }
                        if (selectedFile == file.path) {
                            androidx.compose.foundation.text.selection.SelectionContainer { Text(file.content, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    TextButton(enabled = !busy, onClick = {
                        inspection = AiSourceProject.inspect(files)
                    }) { Text("Check source files") }
                    inspection?.let { findings ->
                        Text("Static checks: empty files, JSON parsing and quoted local script/link paths. Not a compiler or security scan.")
                        if (findings.isEmpty()) Text("No issues found by these checks.")
                        else findings.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (findings.isNotEmpty()) TextButton(enabled = !busy, onClick = {
                            onPrepareChat("Review these static project findings. Return a corrected source-only JSON project using the same format. No build was run.\n" +
                                findings.joinToString("\n").take(4000))
                        }) { Text("Prepare AI repair request") }
                    }
                    TextButton(enabled = !busy, onClick = {
                        aiExport = true; pendingExport = files; export.launch("local-ai-custom-source.zip")
                    }) { Text("Export reviewed AI source ZIP") }
                    TextButton(enabled = !busy, onClick = { aiPreview = null; selectedFile = null; inspection = null }) { Text("Discard AI project preview") }
                }
                if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } }
    )
}
