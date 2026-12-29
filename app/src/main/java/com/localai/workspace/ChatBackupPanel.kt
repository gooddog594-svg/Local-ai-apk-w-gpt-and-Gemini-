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
    var encrypted by remember { mutableStateOf(true) }
    var passphrase by remember { mutableStateOf("") }
    fun clearSecret() { passphrase = "" }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            val secret = if (encrypted) passphrase.toCharArray() else null
            clearSecret()
            busy = true
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val backup = requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            if (secret != null) EncryptedChatBackup.decode(input, secret) else ChatBackup.decode(input)
                        }
                        val missing = ChatBackup.missingSuffix(store.load(), backup)
                        backup to missing.size
                    }
                    pendingRestore = result.first
                    missingCount = result.second
                    status = "Backup checked: ${result.first.size} messages; ${result.second} missing messages can be appended."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Backup is invalid, too large, or conflicts with the current chat. Nothing was restored." }
                finally { secret?.fill('\u0000'); busy = false }
            }
        } else clearSecret()
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && !busy) {
            val secret = if (encrypted) passphrase.toCharArray() else null
            clearSecret()
            busy = true
            scope.launch {
                try {
                    val count = withContext(Dispatchers.IO) {
                        val messages = store.load()
                        val bytes = if (secret != null) EncryptedChatBackup.encode(messages, secret) else ChatBackup.encode(messages)
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        messages.size
                    }
                    status = "$count messages exported. Keep the backup in a private location."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Export failed or exceeds the 4 MiB backup limit." }
                finally { secret?.fill('\u0000'); busy = false }
            }
        } else clearSecret()
    }

    if (visible) AlertDialog(
        onDismissRequest = { if (!busy) { pendingRestore = null; clearSecret(); onClose() } },
        title = { Text("Chat backup") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backups contain chat messages only, not models, attachments, API keys or settings. Encrypted backups require the same passphrase to restore; there is no password recovery. No upload is made by the app.")
                Row {
                    Checkbox(checked = encrypted, enabled = !busy && pendingRestore == null, onCheckedChange = { encrypted = it; clearSecret() })
                    Text(if (encrypted) "Encrypted backup" else "Readable JSON backup", modifier = Modifier.padding(top = 12.dp))
                }
                if (encrypted && pendingRestore == null) OutlinedTextField(
                    value = passphrase, onValueChange = { passphrase = it.take(128) }, enabled = !busy,
                    label = { Text("Passphrase (8–128 characters)") }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                )
                Text(status, style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !busy && pendingRestore == null && (!encrypted || passphrase.length >= 8), onClick = { export.launch(if (encrypted) "local-ai-chat-backup.laib" else "local-ai-chat-backup.json") }) { Text("Export chat backup") }
                TextButton(enabled = !busy && pendingRestore == null && (!encrypted || passphrase.length >= 8), onClick = { importPicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Inspect backup to restore") }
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
        confirmButton = { TextButton(enabled = !busy, onClick = { pendingRestore = null; clearSecret(); onClose() }) { Text("Close") } }
    )
}
