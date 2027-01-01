package com.localai.workspace

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProjectIndexBackupPanel(
    store: ProjectIndexStore, current: ProjectIndex, onClose: () -> Unit, onRestored: (ProjectIndex) -> Unit
) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ProjectIndex?>(null) }
    var status by remember { mutableStateOf("") }

    fun transfer(uri: Uri?, exporting: Boolean) {
        if (uri == null || busy || password.length !in 8..128) {
            password = ""
            return
        }
        val secret = password.toCharArray()
        password = ""
        busy = true
        scope.launch {
            try {
                preview = withContext(Dispatchers.IO) {
                    if (exporting) {
                        val snapshot = store.load()
                        require(snapshot == current) { "Index changed; reopen backup panel" }
                        val encrypted = ProjectIndexBackup.encode(snapshot, secret)
                        requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(encrypted) }
                        null
                    } else {
                        requireNotNull(resolver.openInputStream(uri)).use { ProjectIndexBackup.decode(it, secret) }
                    }
                }
                status = if (exporting) "Encrypted index saved to the selected document." else "Authenticated backup opened. Review before restoring."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                status = if (exporting) "Export failed. Check storage and saved index."
                    else "Cannot open backup. Check passphrase, file type and integrity."
            } finally {
                secret.fill('\u0000')
                busy = false
            }
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { transfer(it, true) }
    val inspect = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { transfer(it, false) }

    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text("Encrypted project backup") },
        text = { Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Includes saved indexed text, edits and entry counts. Original archives, skipped content, unsaved edits and undo history are excluded. Source text may contain private information.")
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotEmpty()) Text(status)
            val backup = preview
            if (backup == null) {
                Text("Keep the passphrase safe; it cannot be recovered.")
                OutlinedTextField(password, { password = it.take(128) }, singleLine = true, enabled = !busy,
                    label = { Text("Passphrase (8–128 characters)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation())
                TextButton(enabled = !busy && password.length >= 8 && current.scanned > 0,
                    onClick = { export.launch("project-index.laip") }) { Text("Export encrypted backup") }
                TextButton(enabled = !busy && password.length >= 8,
                    onClick = { inspect.launch(arrayOf("*/*")) }) { Text("Inspect backup") }
            } else {
                Text("${backup.files.size} indexed files · ${backup.skipped} skipped entries")
                backup.files.forEach { Text("${it.path} · ${it.text.toByteArray(Charsets.UTF_8).size} bytes") }
                Text("Restoration requires an empty private index. Export and clear the current index separately if needed. No files will be run or uploaded.")
                Button(enabled = !busy && current.scanned == 0, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { store.restoreBackup(backup) }
                            onRestored(backup)
                            preview = null
                            status = "Encrypted project index restored locally."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "Restore failed. The saved index must be empty and writable." }
                        finally { busy = false }
                    }
                }) { Text("Restore locally") }
                TextButton(enabled = !busy, onClick = { preview = null; status = "" }) { Text("Discard preview") }
            }
        } },
        confirmButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } })
}
