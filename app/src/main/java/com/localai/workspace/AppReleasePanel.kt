package com.localai.workspace

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
    var expectedHash by remember { mutableStateOf("") }
    var verification by remember { mutableStateOf("") }
    var hashSource by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val installed = BuildConfig.VERSION_NAME
    val apkName = PreviewVersion.parse(installed)?.let(::releaseApkName)
    val checksumPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && apkName != null && !busy) {
            busy = true
            expectedHash = ""
            hashSource = ""
            verification = ""
            job = scope.launch {
                try {
                    expectedHash = runInterruptible(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openInputStream(uri)).use { releaseChecksum(it, apkName) }
                    }
                    hashSource = "Checksum file selected for $apkName"
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { verification = "Checksum file rejected: " + (e.message ?: "invalid file") }
                finally { busy = false; job = null }
            }
        }
    }
    val apkPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !busy) {
            busy = true
            val digest = expectedHash
            verification = ""
            job = scope.launch {
                try { verification = runInterruptible(Dispatchers.IO) { ApkVerification.check(context, uri, digest) } }
                catch (e: CancellationException) { verification = "Verification cancelled"; throw e }
                catch (e: Exception) { verification = "Verification failed: " + (e.message ?: "cannot inspect APK") }
                finally { busy = false; job = null }
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("App release check") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Installed: $installed")
                Text(status, style = MaterialTheme.typography.bodySmall)
                Button(enabled = networkAllowed && !busy, onClick = {
                    busy = true
                    latest = null
                    job = scope.launch {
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
                        finally { busy = false; job = null }
                    }
                }) { Text(if (busy) "Checking…" else "Check for releases") }
                latest?.let { release ->
                    Text(release.tag)
                    release.assets.filter { it.name.endsWith(".apk") }.forEach { asset ->
                        Text("${asset.name} · %.2f MiB".format(asset.bytes / 1048576.0))
                    }
                    val reference = release.assets.singleOrNull { it.name == apkName }?.sha256
                    if (reference != null) {
                        TextButton(enabled = !busy, onClick = {
                            expectedHash = reference
                            hashSource = "GitHub asset digest · ${release.tag}"
                            verification = ""
                        }) { Text("Use release SHA-256") }
                    }
                    TextButton(enabled = networkAllowed && !busy, onClick = {
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$APP_REPOSITORY/releases/tag/${encodeGitHubComponent(release.tag)}"))) }
                        catch (_: Exception) { status = "Could not open the official release page." }
                    }) { Text("Open official release page") }
                    Text("Asset metadata only. This check has not downloaded or verified the APK checksum/signature, and cannot guarantee update compatibility. Android installation remains your choice.", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Text("Check a downloaded APK locally")
                Text("Paste the SHA-256 digest from the official release checksum file. A matching digest alone does not authenticate a download; the app also checks the installed signing certificate. No installation or network request occurs here.", style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !busy && apkName != null, onClick = {
                    checksumPicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                }) { Text("Read SHA256SUMS.txt") }
                if (hashSource.isNotBlank()) Text(hashSource, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = expectedHash, enabled = !busy, onValueChange = { expectedHash = it.take(128); verification = ""; hashSource = "Manually entered digest" }, label = { Text("Expected SHA-256") }, maxLines = 2)
                Button(enabled = !busy && runCatching { ApkVerification.normalizeHash(expectedHash) }.isSuccess, onClick = {
                    apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
                }) { Text("Select APK and verify") }
                if (busy && job != null) TextButton(onClick = { job?.cancel() }) { Text("Cancel operation") }
                if (verification.isNotBlank()) Text(verification, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } }
    )
}
