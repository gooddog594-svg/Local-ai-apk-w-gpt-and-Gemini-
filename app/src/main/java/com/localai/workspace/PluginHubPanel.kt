package com.localai.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun PluginHubPanel(onClose: () -> Unit) {
    var raw by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PluginManifest?>(null) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
    AlertDialog(onDismissRequest = onClose, title = { Text("Plugin Hub preview") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Import or paste a plugin JSON manifest to inspect its identity and requested permissions. Nothing is installed or executed.")
                TextButton(enabled = !importing, onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text(if (importing) "Reading…" else "Import manifest file") }
                OutlinedTextField(enabled = !importing, value = raw, onValueChange = {
                    raw = it.take(16385)
                    preview = null
                    error = ""
                }, label = { Text("Manifest JSON") }, modifier = Modifier.fillMaxWidth(), maxLines = 6)
                Button(enabled = !importing && raw.isNotBlank(), onClick = {
                    preview = null
                    error = ""
                    try { preview = PluginManifest.parse(raw) }
                    catch (_: Exception) { error = "Invalid or unsupported plugin manifest." }
                }) { Text("Validate manifest") }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                preview?.let {
                    Text(it.descriptor.displayName + " · " + it.version)
                    Text(it.descriptor.id)
                    Text(it.description)
                    Text("Requested permissions: " + it.descriptor.permissions.joinToString().ifEmpty { "None" })
                    Text("No permissions granted. Execution unavailable.")
                }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Close") } })
}
