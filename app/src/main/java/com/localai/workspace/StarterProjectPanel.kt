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
internal fun StarterProjectPanel(visible: Boolean, onClose: () -> Unit, latestAssistantReply: String?, workspace: GitHubWorkspaceStore, onPrepareChat: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(StarterKind.TASKS) }
    var goal by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<List<StarterFile>?>(null) }
    var aiPreview by remember { mutableStateOf(false) }
    var reviewedFiles by remember { mutableStateOf(emptySet<String>()) }
    var selectedFile by remember { mutableStateOf<StarterFile?>(null) }
    var pendingExport by remember { mutableStateOf<List<StarterFile>?>(null) }
    var status by remember { mutableStateOf("") }
    var stagePreview by remember { mutableStateOf<List<StarterFile>?>(null) }
    var repository by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("main") }
    var folder by remember { mutableStateOf("web-app") }
    var busy by remember { mutableStateOf(false) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val files = pendingExport
        pendingExport = null
        if (uri != null && files != null && !busy) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { StarterProject.writeZip(files, it) }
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
                    try { preview = StarterProject.create(title, kind); aiPreview = false; reviewedFiles = emptySet(); status = "Generated 4 source files" }
                    catch (_: Exception) { status = "Invalid project name"; preview = null }
                }) { Text("Generate source project") }
                preview?.let { files ->
                    if (aiPreview) Text("Untrusted AI-generated source; review all files. The app does not execute or verify generated code.", color = MaterialTheme.colorScheme.error)
                    files.forEach { file ->
                        TextButton(enabled = !busy, onClick = { selectedFile = file }) {
                            Text("${file.path} · ${file.content.toByteArray(Charsets.UTF_8).size} bytes" + if (file.path in reviewedFiles) " · reviewed" else "")
                        }
                    }
                    TextButton(enabled = !busy && (!aiPreview || reviewedFiles.size == files.size), onClick = { pendingExport = files; export.launch("local-ai-starter.zip") }) { Text("Export project ZIP") }
                    TextButton(enabled = !busy && reviewedFiles.size == files.size, onClick = { stagePreview = files }) {
                        Text("Stage reviewed files for GitHub")
                    }
                    if (reviewedFiles.size < files.size) Text("Review each file to enable GitHub staging.", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Text("Plan customised features with AI")
                OutlinedTextField(goal, { goal = it.take(2000) }, label = { Text("What should the app do?") }, enabled = !busy, minLines = 2, maxLines = 4)
                TextButton(enabled = !busy && title.isNotBlank() && goal.isNotBlank(), onClick = {
                    onPrepareChat("Plan a small offline-first web project named '${title.trim()}', based on a ${kind.label} starter. Requirements: $goal\nReturn a file-by-file implementation plan, test checklist, and suggested changes. Do not claim any build or test was run. Do not request credentials.")
                }) { Text("Prepare AI project plan") }
                TextButton(enabled = !busy && title.isNotBlank() && goal.isNotBlank(), onClick = {
                    onPrepareChat(StarterSourceProposal.prompt(title, goal))
                }) { Text("Prepare AI source generation request") }
                TextButton(enabled = !busy && !latestAssistantReply.isNullOrBlank(), onClick = {
                    busy = true
                    preview = null; reviewedFiles = emptySet(); aiPreview = false
                    val reply = latestAssistantReply.orEmpty()
                    scope.launch {
                        try {
                            preview = withContext(Dispatchers.Default) { StarterSourceProposal.parse(reply) }
                            aiPreview = true; status = "Four source files accepted for manual review. No code was run."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "Latest reply is not a complete, supported four-file JSON source proposal." }
                        finally { busy = false }
                    }
                }) { Text("Review source proposal from latest AI reply") }
                if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } }
    )
    if (visible) stagePreview?.let { files ->
        val target = runCatching { GitHubTarget(repository.trim(), branch.trim()) }.getOrNull()
        val prefix = folder.trim()
        AlertDialog(onDismissRequest = { stagePreview = null }, title = { Text("Stage four new files locally?") },
            text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(repository, { repository = it.take(201) }, label = { Text("Owner/repository") }, singleLine = true)
                OutlinedTextField(branch, { branch = it.take(200) }, label = { Text("Source branch") }, singleLine = true)
                OutlinedTextField(folder, { folder = it.take(80) }, label = { Text("New folder name") }, singleLine = true)
                files.forEach { Text("$prefix/${it.path}") }
                Text("Saved on this device only. Open GitHub repository and check staged revisions before publishing. Existing staged paths cannot be replaced here.")
            } },
            confirmButton = { TextButton(enabled = target != null && validStarterFolder(prefix), onClick = {
                val selected = target ?: return@TextButton
                stagePreview = null
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { workspace.stageStarter(selected, prefix, files) }
                        status = "Four files staged locally. Open GitHub repository to check revisions."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "Staging failed. Check saved workspace, repository, branch, folder and the eight-file limit." }
                    finally { busy = false }
                }
            }) { Text("Stage locally") } },
            dismissButton = { TextButton(onClick = { stagePreview = null }) { Text("Cancel") } })
    }
    if (visible) selectedFile?.let { file ->
        AlertDialog(onDismissRequest = { selectedFile = null }, title = { Text(file.path) },
            text = { Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                androidx.compose.foundation.text.selection.SelectionContainer { Text(file.content, style = MaterialTheme.typography.bodySmall) }
            } },
            confirmButton = { TextButton(onClick = { reviewedFiles = reviewedFiles + file.path; selectedFile = null }) { Text("Mark reviewed") } },
            dismissButton = { TextButton(onClick = { selectedFile = null }) { Text("Back") } })
    }
}
