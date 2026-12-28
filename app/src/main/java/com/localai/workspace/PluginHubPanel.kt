package com.localai.workspace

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
    AlertDialog(onDismissRequest = onClose, title = { Text("Plugin Hub preview") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paste a plugin JSON manifest to inspect its identity and requested permissions. Nothing is installed or executed.")
                OutlinedTextField(value = raw, onValueChange = {
                    raw = it.take(16384)
                    preview = null
                    error = ""
                }, label = { Text("Manifest JSON") }, modifier = Modifier.fillMaxWidth(), maxLines = 6)
                Button(enabled = raw.isNotBlank(), onClick = {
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
