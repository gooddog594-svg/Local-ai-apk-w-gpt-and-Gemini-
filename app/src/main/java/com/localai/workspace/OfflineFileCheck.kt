package com.localai.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

@Composable
internal fun OfflineFileCheck(available: Boolean, onBusy: (Boolean) -> Unit) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    var expected by remember { mutableStateOf("") }
    var report by remember { mutableStateOf("") }
    var task by remember { mutableStateOf<Job?>(null) }
    val normalized = FileIntegrity.expected(expected)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && available && visible && task == null) {
            val reference = normalized
            onBusy(true)
            report = "Reading selected file…"
            task = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val job = coroutineContext[Job]
                    val digest = runInterruptible(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(uri)).use { input ->
                            FileIntegrity.hash(input) { bytes ->
                                scope.launch {
                                    if (job?.isActive == true) report = FileIntegrity.progressLabel(bytes, null)
                                }
                            }
                        }
                    }
                    report = when (reference) {
                        null -> "Calculated SHA-256"
                        digest -> "SHA-256 matches"
                        else -> "Checksum mismatch. Do not use the file until verified."
                    } + "\n" + digest
                } catch (e: CancellationException) {
                    report = "Check cancelled"
                    throw e
                } catch (_: Exception) {
                    report = "Cannot read the complete file."
                } finally {
                    task = null
                    onBusy(false)
                }
            }
            task?.start()
        }
    }
    TextButton(enabled = available && task == null, onClick = { visible = !visible }) {
        Text(if (visible) "Hide file checker" else "Check a file against SHA-256")
    }
    if (visible) {
        Text("Choose a local file. Cloud storage may download it. A match verifies file contents. Check the publisher separately.")
        OutlinedTextField(expected, { expected = it; report = "" }, enabled = available && task == null,
            label = { Text("Optional expected SHA-256") }, maxLines = 4,
            isError = expected.isNotBlank() && normalized == null)
        if (task != null) TextButton(onClick = { task?.cancel() }) { Text("Cancel file check") }
        else TextButton(enabled = available && (expected.isBlank() || normalized != null),
            onClick = { picker.launch(arrayOf("*/*")) }) { Text("Choose file") }
        if (report.isNotEmpty()) SelectionContainer { Text(report, style = MaterialTheme.typography.bodySmall) }
    }
}
