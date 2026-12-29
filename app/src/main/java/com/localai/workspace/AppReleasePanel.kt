package com.localai.workspace

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

private const val APP_REPOSITORY = "gooddog594-svg/Local-ai-apk-w-gpt-and-Gemini-"

@Composable
internal fun AppReleasePanel(networkAllowed: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var latest by remember { mutableStateOf<GitHubReleaseInfo?>(null) }
    var status by remember { mutableStateOf(if (networkAllowed) "Check the official repository for a compatible release." else "Offline-only mode blocks release checks.") }
    val installed = BuildConfig.VERSION_NAME
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("App release check") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Installed: $installed")
                Text(status, style = MaterialTheme.typography.bodySmall)
                Button(enabled = networkAllowed && !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val releases = runInterruptible(Dispatchers.IO) {
                                GitHubRepository(GitHubHttpsTransport(null, networkAllowed, writesAllowed = false))
                                    .releases(GitHubTarget(APP_REPOSITORY, "main"))
                            }
                            val found = latestCompatibleRelease(installed, releases)
                            latest = found
                            val current = PreviewVersion.parse(installed)
                            val candidate = found?.let { PreviewVersion.parse(it.tag) }
                            status = when {
                                found == null || candidate == null || current == null -> "No matching published APK and checksum found in the first 20 releases."
                                candidate > current -> "Newer compatible preview available: ${found.tag}"
                                else -> "No newer compatible version in the first 20 releases."
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "Release check failed. No download or installation occurred." }
                        finally { busy = false }
                    }
                }) { Text(if (busy) "Checking…" else "Check for releases") }
                latest?.let { release ->
                    Text(release.tag)
                    release.assets.filter { it.name.endsWith(".apk") }.forEach { asset ->
                        Text("${asset.name} · %.2f MiB".format(asset.bytes / 1048576.0))
                    }
                    TextButton(enabled = networkAllowed && !busy, onClick = {
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$APP_REPOSITORY/releases/tag/${encodeGitHubComponent(release.tag)}"))) }
                        catch (_: Exception) { status = "Could not open the official release page." }
                    }) { Text("Open official release page") }
                    Text("Asset metadata only. This check has not downloaded or verified the APK checksum/signature, and cannot guarantee update compatibility. Android installation remains your choice.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } }
    )
}
