package com.localai.workspace

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun QuickStartPanel(
    ramGiB: Double, availableGiB: Double, localEnabled: Boolean,
    modelSelected: Boolean, profile: String,
    advanced: Boolean, onMode: (Boolean) -> Unit,
    onModels: () -> Unit, onOptions: () -> Unit, onGitHub: () -> Unit,
    onProjectFiles: () -> Unit, onTasks: () -> Unit, onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Get started") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This workspace supports local chat, compatible online providers, repository editing and offline file tools.")
                Text("Choose workspace mode", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !advanced, onClick = { onMode(false) }, label = { Text("Beginner") })
                    FilterChip(selected = advanced, onClick = { onMode(true) }, label = { Text("Advanced") })
                }
                Text(if (advanced) "Chat, GitHub, project files, tasks and plugins." else "Chat, model setup and guided next steps. Switch modes anytime in Options.")
                Text("Device: %.1f GiB RAM · %.1f GiB currently available".format(ramGiB, availableGiB))
                Text("Memory profile: $profile. Your existing settings will not be changed automatically.", style = MaterialTheme.typography.bodySmall)
                if (localEnabled) {
                    Text(if (modelSelected) "A local model is selected." else "No local model is selected.", style = MaterialTheme.typography.titleSmall)
                    Text(if (availableGiB >= 2.0) "Start with a small 0.5–0.8B Q4 GGUF. Larger models may not fit." else "Available memory is limited. Small models may still fail to load; close unused apps normally and try later.")
                    TextButton(onClick = onModels) { Text("Browse or select local model") }
                    TextButton(onClick = onOptions) { Text("Review memory options") }
                } else Text("This developer APK has no local inference engine. Use the standard ARM64 preview for offline chat.")
                HorizontalDivider()
                Text("Online chat uses official APIs with eligible credentials, explicit send confirmation and potential charges. You can use local mode without an account.", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                if (advanced) {
                Text("Projects", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onGitHub) { Text("Open GitHub workspace") }
                TextButton(onClick = onProjectFiles) { Text("Inspect local project files") }
                TextButton(onClick = onTasks) { Text("Open workspace tasks") }
                }
                Text("You can return to this guide from the menu. Nothing is downloaded or published automatically.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Continue to chat") } }
    )
}
