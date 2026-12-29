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
import kotlinx.coroutines.runInterruptible

@Composable
internal fun GitHubBackupPanel(visible: Boolean, onClose: () -> Unit, store: GitHubWorkspaceStore) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var passphrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<GitHubWorkspaceSnapshot?>(null) }

    fun clear() { passphrase = ""; preview = null }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && !busy) {
            val secret = passphrase.toCharArray()
            clear(); busy = true
            scope.launch {
                try {
                    val count = runInterruptible(Dispatchers.IO) {
                        val snapshot = store.load()
                        val bytes = EncryptedGitHubBackup.encode(snapshot, secret)
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        snapshot.staged.size
                    }
                    status = "Exported $count staged files and saved context."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Backup failed: invalid workspace, inaccessible destination or 8 MiB limit." }
                finally { secret.fill('\u0000'); busy = false }
            }
        } else clear()
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            val secret = passphrase.toCharArray()
            clear(); busy = true
            scope.launch {
                try {
                    preview = runInterruptible(Dispatchers.IO) {
                        val decoded = requireNotNull(context.contentResolver.openInputStream(uri)).use { EncryptedGitHubBackup.decode(it, secret) }
                        check(EncryptedGitHubBackup.canRestore(store.load(), decoded)) { "Conflicting local staging" }
                        decoded
                    }
                    status = "Backup authenticated and checked. Review before restoring."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Invalid password, damaged backup or conflicting existing workspace. Nothing changed." }
                finally { secret.fill('\u0000'); busy = false }
            }
        } else clear()
    }
    if (visible) AlertDialog(
        onDismissRequest = { if (!busy) { clear(); onClose() } },
        title = { Text("Repository workspace backup") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Encrypted local staging and saved context (up to 8 MiB). No API keys, credentials, published branch or PR metadata, model weights or remote writes. Keep the passphrase; it cannot be recovered.")
                if (preview == null) {
                    OutlinedTextField(passphrase, { passphrase = it.take(128) }, label = { Text("Passphrase (8–128 characters)") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), singleLine = true, enabled = !busy)
                    TextButton(enabled = !busy && passphrase.length >= 8, onClick = { export.launch("local-ai-github-workspace.laig") }) { Text("Export encrypted workspace") }
                    TextButton(enabled = !busy && passphrase.length >= 8, onClick = { importPicker.launch(arrayOf("application/octet-stream", "*/*")) }) { Text("Inspect encrypted workspace backup") }
                }
                preview?.let { snapshot ->
                    Text("${snapshot.staged.size} staged files · ${snapshot.context.size} saved context files")
                    snapshot.staged.forEach { Text("Staged: ${it.original.target.repository}/${it.original.path}", style = MaterialTheme.typography.bodySmall) }
                    snapshot.context.forEach { Text("Context: ${it.target.repository}/${it.path}", style = MaterialTheme.typography.bodySmall) }
                    Text("Restore only into empty or identical staging. Existing work is never overwritten. Remote revisions must be checked before any push.")
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                runInterruptible(Dispatchers.IO) { store.restoreBackup(snapshot) }
                                status = "Workspace restored privately. Open GitHub to review current revisions."
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { status = "Restore refused; existing workspace preserved." }
                            finally { preview = null; busy = false }
                        }
                    }) { Text("Confirm restore") }
                    TextButton(enabled = !busy, onClick = { clear() }) { Text("Discard preview") }
                }
                if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = { clear(); onClose() }) { Text("Close") } }
    )
}
