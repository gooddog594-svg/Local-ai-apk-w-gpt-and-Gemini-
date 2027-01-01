package com.localai.workspace

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Request survives navigation to chat, but is never persisted or executed automatically. */
@Composable
internal fun ProjectChangePanel(
    visible: Boolean, index: ProjectIndex, latestAssistantReply: String?, busy: Boolean,
    onClose: () -> Unit, onPrepareDraft: (String) -> Unit, onApply: (ProjectChangeReview) -> Unit
) {
    var paths by remember { mutableStateOf(emptySet<String>()) }
    var goal by remember { mutableStateOf("") }
    var request by remember { mutableStateOf<ProjectChangeRequest?>(null) }
    var review by remember { mutableStateOf<ProjectChangeReview?>(null) }
    var reviewed by remember { mutableStateOf(emptySet<String>()) }
    var selected by remember { mutableStateOf<IndexedProjectFile?>(null) }
    var status by remember { mutableStateOf("") }
    fun resetReview() {
        review = null; reviewed = emptySet(); selected = null
    }
    if (!visible) return
    val eligible = index.files.filter { it.text.toByteArray(Charsets.UTF_8).size <= ProjectChangeProposal.MAX_INPUT_BYTES }
    val selection = paths.intersect(eligible.map { it.path }.toSet())
    val activeRequest = request
    val activeReview = review
    AlertDialog(onDismissRequest = { if (!busy) { resetReview(); onClose() } }, title = { Text("AI multi-file edit") },
        text = { Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Choose up to three complete source files (2 KiB each). Review private data before sending the chat draft. No changes are applied automatically.")
            if (activeReview == null) {
                eligible.forEach { file ->
                    val checked = file.path in selection
                    Row {
                        Checkbox(checked, { value ->
                            paths = if (value) selection + file.path else selection - file.path
                        }, enabled = !busy && (checked || selection.size < 3))
                        Text(file.path, modifier = Modifier.padding(top = 12.dp))
                    }
                }
                if (eligible.isEmpty()) Text("No indexed files within the selection size limit.")
                OutlinedTextField(goal, { goal = it.take(1000) }, label = { Text("Describe the change") }, enabled = !busy, minLines = 2, maxLines = 4)
                Button(enabled = !busy && selection.isNotEmpty() && goal.isNotBlank(), onClick = {
                    runCatching {
                        val next = ProjectChangeProposal.prepare(index, selection)
                        val draft = ProjectChangeProposal.prompt(next, goal)
                        request = next; resetReview(); status = "Request prepared. Return here after receiving the AI reply."
                        onPrepareDraft(draft)
                    }.onFailure { status = "Could not prepare source request." }
                }) { Text("Prepare AI edit request") }
                if (activeRequest != null) {
                    Text("Pending request · ${activeRequest.originals.size} selected files")
                    TextButton(enabled = !busy && activeRequest.matches(index) && !latestAssistantReply.isNullOrBlank(), onClick = {
                        runCatching { ProjectChangeProposal.parse(activeRequest, latestAssistantReply.orEmpty()) }
                            .onSuccess { review = it; reviewed = emptySet(); status = "Review all changed files before saving." }
                            .onFailure { status = "Reply is invalid, unrelated to this request, or exceeds the edit limits." }
                    }) { Text("Review latest AI reply") }
                    if (!activeRequest.matches(index)) Text("Selected source changed. Prepare a new request.")
                    TextButton(enabled = !busy, onClick = { request = null; resetReview(); status = "" }) { Text("Discard pending request") }
                }
            } else {
                Text("Untrusted proposed source. Inspect both complete versions of every changed file; no test or build was performed.", color = MaterialTheme.colorScheme.error)
                activeReview.replacements.forEach { file ->
                    TextButton(enabled = !busy, onClick = { selected = file }) {
                        Text(file.path + if (file.path in reviewed) " · reviewed" else "")
                    }
                }
                Text("Saving replaces the selected indexed text together, with one-step rollback. Original files are unchanged.")
                Button(enabled = !busy && reviewed.size == activeReview.replacements.size && activeReview.request.matches(index),
                    onClick = { onApply(activeReview); request = null; resetReview(); onClose() }) { Text("Save reviewed changes") }
                TextButton(enabled = !busy, onClick = { resetReview() }) { Text("Discard review") }
            }
            if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
        } }, confirmButton = { TextButton(enabled = !busy, onClick = { resetReview(); onClose() }) { Text("Close") } })
    selected?.let { replacement ->
        val original = activeReview?.request?.originals?.singleOrNull { it.path == replacement.path }
        if (original != null) AlertDialog(onDismissRequest = { selected = null }, title = { Text(replacement.path) },
            text = { Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text("Original")
                SelectionContainer { Text(original.text, style = MaterialTheme.typography.bodySmall) }
                HorizontalDivider()
                Text("Proposed")
                SelectionContainer { Text(replacement.text, style = MaterialTheme.typography.bodySmall) }
            } }, confirmButton = { TextButton(onClick = { reviewed = reviewed + replacement.path; selected = null }) { Text("Mark reviewed") } },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Back") } })
    }
}
