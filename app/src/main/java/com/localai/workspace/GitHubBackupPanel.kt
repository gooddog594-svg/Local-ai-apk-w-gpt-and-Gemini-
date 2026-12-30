package com.localai.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation

@Composable
internal fun GitHubBackupPanel(visible: Boolean, onClose: () -> Unit, store: GitHubWorkspaceStore) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<GitHubWorkspaceSnapshot?>(null) }
    var status by remember { mutableStateOf("") }

    fun close() {
        if (busy) return
        password = ""
        preview = null
        status = ""
        onClose()
    }

    fun transfer(uri: android.net.Uri?, exporting: Boolean) {
        if (uri == null || !visible || busy || password.length !in 8..128) {
            password = ""
            return
        }
        val secret = password.toCharArray()
        password = ""
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (exporting) {
                        val bytes = GitHubWorkspaceBackup.encode(store.load(), secret)
                        requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        null
                    } else {
                        requireNotNull(resolver.openInputStream(uri)).use { GitHubWorkspaceBackup.decode(it, secret) }
                    }
                }
                preview = result
                status = if (exporting) "Encrypted workspace exported." else "Check the contents before restoring."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                status = if (exporting) "Export failed. Check storage and use a nonempty workspace up to 4 MiB."
                    else "Cannot open backup. Check the passphrase and select a valid workspace archive."
            } finally {
                secret.fill('\u0000')
                busy = false
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { transfer(it, true) }
    val inspect = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { transfer(it, false) }

    if (visible) AlertDialog(onDismissRequest = { close() }, title = { Text("GitHub workspace backup") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Includes staged edits, selected context and saved review links. Files may contain secrets. Unsaved editor changes and account credentials are excluded. Maximum 4 MiB before encryption.")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (status.isNotEmpty()) Text(status)
                val backup = preview
                if (backup == null) {
                    Text("Keep your passphrase safe. It cannot be recovered.")
                    OutlinedTextField(value = password, onValueChange = { if (it.length <= 128) password = it },
                        enabled = !busy, singleLine = true, label = { Text("Passphrase (8–128 characters)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation())
                    TextButton(enabled = !busy && password.length >= 8, onClick = { export.launch("github-workspace.laiw") }) { Text("Export encrypted backup") }
                    TextButton(enabled = !busy && password.length >= 8, onClick = { inspect.launch(arrayOf("*/*")) }) { Text("Inspect backup") }
                } else {
                    fun describe(file: GitHubFile) = "${file.target.repository} @ ${file.target.branch} / ${file.path}"
                    backup.staged.forEach { Text("Staged edit · " + describe(it.original)) }
                    backup.context.forEach { Text("Context · " + describe(it)) }
                    backup.published?.let { Text("Review · ${it.target.repository} @ ${it.branch} · ${it.commitSha.take(10)}") }
                    backup.pullRequest?.let { Text(it.url) }
                    Text("Restores only into an empty local workspace. Review all staged changes and check remote revisions before publishing.")
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { store.restoreBackup(backup) }
                                status = "Restored locally. Open GitHub to review."
                                preview = null
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { status = "Restore failed. Check storage and confirm the workspace is empty." }
                            finally { busy = false }
                        }
                    }) { Text("Restore locally") }
                    TextButton(enabled = !busy, onClick = { preview = null; status = "" }) { Text("Discard preview") }
                }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = { close() }) { Text("Close") } })
}
