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

@Composable
internal fun ChatBackupPanel(
    visible: Boolean,
    onClose: () -> Unit,
    store: ChatStore,
    onRestored: (List<Pair<String, String>>) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Export or restore a text-only conversation.") }
    var pendingRestore by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var missingCount by remember { mutableStateOf(0) }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val backup = requireNotNull(context.contentResolver.openInputStream(uri)).use(ChatBackup::decode)
                        val missing = ChatBackup.missingSuffix(store.load(), backup)
                        backup to missing.size
                    }
                    pendingRestore = result.first
                    missingCount = result.second
                    status = "Backup checked: ${result.first.size} messages; ${result.second} missing messages can be appended."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Backup is invalid, too large, or conflicts with the current chat. Nothing was restored." }
                finally { busy = false }
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    val count = withContext(Dispatchers.IO) {
                        val messages = store.load()
                        val bytes = ChatBackup.encode(messages)
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        messages.size
                    }
                    status = "$count messages exported. Keep the backup in a private location."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Export failed or exceeds the 4 MiB backup limit." }
                finally { busy = false }
            }
        }
    }

    if (visible) AlertDialog(
        onDismissRequest = { if (!busy) { pendingRestore = null; onClose() } },
        title = { Text("Chat backup") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backups contain chat messages as readable JSON, not models, attachments, API keys or settings. Choose a private destination. No upload is made by the app.")
                Text(status, style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !busy && pendingRestore == null, onClick = { export.launch("local-ai-chat-backup.json") }) { Text("Export chat backup") }
                TextButton(enabled = !busy && pendingRestore == null, onClick = { importPicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Inspect backup to restore") }
                val backup = pendingRestore
                if (backup != null) {
                    Text("Append $missingCount missing messages? Existing messages will not be deleted or duplicated.")
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                val restored = withContext(Dispatchers.IO) { store.restoreBackup(backup) }
                                onRestored(restored)
                                status = "Restore finished: ${restored.size} total messages."
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { status = "Restore refused or failed; existing chat preserved." }
                            finally { pendingRestore = null; busy = false }
                        }
                    }) { Text("Confirm restore") }
                    TextButton(enabled = !busy, onClick = { pendingRestore = null; status = "Restore cancelled" }) { Text("Discard preview") }
                }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = { pendingRestore = null; onClose() }) { Text("Close") } }
    )
}
