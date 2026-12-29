package com.localai.workspace

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** A local review can pause at a checkpoint instead of starting another inference under resource pressure. */
internal class ReviewResourcePause : Exception()

/** Keep this host composed even when its dialog is hidden so local work can continue. */
@Composable
internal fun WorkspaceTasks(
    visible: Boolean,
    onClose: () -> Unit,
    queue: TaskQueueStore,
    workspace: GitHubWorkspaceStore,
    selectedModel: java.io.File?,
    canStartAi: Boolean,
    onAiBusy: (Boolean) -> Unit,
    generateLocalReview: suspend (java.io.File, String) -> String,
    onPrepareResult: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var tasks by remember { mutableStateOf(emptyList<TaskCheckpoint>()) }
    var ready by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var runningId by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var requestedStop by remember { mutableStateOf<TaskPhase?>(null) }
    var runLimit by remember { mutableStateOf(15) }
    var limitMenu by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Restoring saved tasks…") }

    LaunchedEffect(queue) {
        try {
            tasks = withContext(Dispatchers.IO) { queue.recoverInterrupted() }
            ready = true
            status = "Saved tasks restored. Interrupted work requires an explicit resume."
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "Task storage could not be read. Existing data was not replaced." }
    }

    fun mutate(action: () -> Unit) {
        if (!ready || editing || runningId != null) return
        editing = true
        scope.launch {
            try {
                tasks = withContext(Dispatchers.IO) { action(); queue.load() }
                status = "Task queue saved"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "Task could not be changed. Reload the app to check saved state." }
            finally { editing = false }
        }
    }

    fun start(task: TaskCheckpoint) {
        val ai = task.title == WorkspaceReview.AI_TITLE
        if (!ready || editing || runningId != null || task.title !in setOf(WorkspaceReview.TITLE, WorkspaceReview.AI_TITLE)) return
        val model = selectedModel
        if (ai && (!canStartAi || model == null)) return
        runningId = task.id
        if (ai) onAiBusy(true)
        requestedStop = null
        status = "Reading saved workspace…"
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val startedAt = android.os.SystemClock.elapsedRealtime()
            fun elapsed(): Long = (task.activeMillis + (android.os.SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)).coerceAtMost(31_536_000_000L)
            try {
                val runWork: suspend () -> Unit = runWork@{
                // Freeze the input in memory. If it changes before a later resume, stop rather than mixing reports.
                val snapshot = withContext(Dispatchers.IO) { workspace.load() }
                val fingerprint = withContext(Dispatchers.Default) {
                    if (ai) WorkspaceReview.aiFingerprint(snapshot, requireNotNull(model)) else WorkspaceReview.fingerprint(snapshot)
                }
                require(task.reviewFingerprint == null || task.reviewFingerprint == fingerprint) {
                    "Workspace changed since this review started. Cancel and create a new review."
                }
                var current = withContext(Dispatchers.IO) {
                    queue.transition(task, task.copy(phase = TaskPhase.RUNNING, reviewFingerprint = fingerprint, activeMillis = elapsed()))
                }
                tasks = withContext(Dispatchers.IO) { queue.load() }
                for (index in current.completedSteps until WorkspaceReview.STEPS) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    status = "Reviewing workspace · step ${index + 1} of ${WorkspaceReview.STEPS}"
                    val note = if (ai) {
                        val prompt = withContext(Dispatchers.Default) { WorkspaceReview.aiPrompt(snapshot, index) }
                        try {
                            WorkspaceReview.aiNote(generateLocalReview(requireNotNull(model), prompt))
                        } catch (_: ReviewResourcePause) {
                            withContext(Dispatchers.IO) {
                                queue.transition(current, current.copy(phase = TaskPhase.PAUSED, activeMillis = elapsed()))
                            }
                            tasks = withContext(Dispatchers.IO) { queue.load() }
                            status = "Review paused before the next inference because Android reports low RAM or critical heat. Resume when resources recover."
                            return@runWork
                        }
                    } else withContext(Dispatchers.Default) { WorkspaceReview.step(snapshot, index) }
                    current = withContext(Dispatchers.IO) {
                        queue.transition(current, current.copy(completedSteps = index + 1, reviewNotes = current.reviewNotes + note, activeMillis = elapsed()))
                    }
                    tasks = withContext(Dispatchers.IO) { queue.load() }
                }
                withContext(Dispatchers.IO) { queue.transition(current, current.copy(phase = TaskPhase.COMPLETED, activeMillis = elapsed())) }
                tasks = withContext(Dispatchers.IO) { queue.load() }
                status = if (ai) "Local AI review complete. Suggestions saved; no edits or tests were run." else "Local review complete. Results saved; no remote changes made."
                }
                if (task.maxRunMinutes > 0) withTimeout(task.maxRunMinutes * 60000L) { runWork() } else runWork()
            } catch (e: CancellationException) {
                val timedOut = e is TimeoutCancellationException
                val stop = if (timedOut) TaskPhase.PAUSED else requestedStop
                // Explicit stop or a per-run timeout checkpoints; lifecycle cancellation is recovered next opening.
                if (stop != null) withContext(NonCancellable) {
                    try {
                        tasks = withContext(Dispatchers.IO) {
                            val latest = queue.load().single { it.id == task.id }
                            if (latest.phase in setOf(TaskPhase.RUNNING, TaskPhase.QUEUED, TaskPhase.PAUSED, TaskPhase.INTERRUPTED)
                                && latest.phase != stop) {
                                // Interrupted -> pause is not a valid transition, leave it interrupted.
                                if (!(latest.phase == TaskPhase.INTERRUPTED && stop == TaskPhase.PAUSED))
                                    queue.transition(latest, latest.copy(phase = stop, activeMillis = maxOf(latest.activeMillis, elapsed())))
                            }
                            queue.load()
                        }
                        status = if (tasks.any { it.id == task.id && it.phase == TaskPhase.COMPLETED }) "Review completed before stop was saved." else if (timedOut) "Per-run time limit reached. Saved progress can be resumed." else "Stop requested; see saved task state."
                    } catch (_: Exception) { status = "Could not save stop state. Reopen the app to recover." }
                }
                throw e
            } catch (_: Exception) {
                try {
                    tasks = withContext(Dispatchers.IO) {
                        val latest = queue.load().single { it.id == task.id }
                        if (latest.phase in setOf(TaskPhase.RUNNING, TaskPhase.QUEUED, TaskPhase.PAUSED, TaskPhase.INTERRUPTED))
                            queue.transition(latest, latest.copy(phase = TaskPhase.FAILED, activeMillis = maxOf(latest.activeMillis, elapsed())))
                        queue.load()
                    }
                    status = "Review failed or its input changed. Check saved context and selected model before starting a fresh retry."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "Could not persist review failure. Reopen the app to recover." }
            } finally {
                if (ai) onAiBusy(false)
                runningId = null
                requestedStop = null
                job = null
            }
        }
    }

    if (visible) AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Workspace tasks") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text("Review saved GitHub files offline. Tasks run while the app is open, even if this panel is closed. You can run deterministic checks or ask the selected local model for four short review findings. No remote requests, builds or commits are executed.")
                    Text(status, style = MaterialTheme.typography.bodySmall)
                    Box {
                        TextButton(enabled = ready && !editing && runningId == null, onClick = { limitMenu = true }) {
                            Text(if (runLimit == 0) "Run limit: until finished" else "Run limit: $runLimit min")
                        }
                        DropdownMenu(expanded = limitMenu, onDismissRequest = { limitMenu = false }) {
                            listOf(5, 15, 30, 60, 90, 180, 360, 0).forEach { minutes ->
                                DropdownMenuItem(text = { Text(if (minutes == 0) "Until finished (within app lifetime)" else "$minutes minutes") }, onClick = { runLimit = minutes; limitMenu = false })
                            }
                        }
                    }
                    Text("Per-run limit pauses work; resuming starts a new timer. Interrupted time after the last checkpoint is not measured.", style = MaterialTheme.typography.bodySmall)
                    Button(enabled = ready && !editing && runningId == null && tasks.size < 64, onClick = {
                        mutate { queue.enqueue(TaskCheckpoint(UUID.randomUUID().toString(), WorkspaceReview.TITLE, TaskPhase.QUEUED, 0, maxRunMinutes = runLimit)) }
                    }) { Text("Queue workspace review") }
                    Button(enabled = ready && !editing && runningId == null && tasks.size < 64, onClick = {
                        mutate { queue.enqueue(TaskCheckpoint(UUID.randomUUID().toString(), WorkspaceReview.AI_TITLE, TaskPhase.QUEUED, 0, maxRunMinutes = runLimit)) }
                    }) { Text("Queue local AI review") }
                    if (!canStartAi && runningId == null) Text("To start an AI review, choose Local mode, select a GGUF model, and add repository context.", style = MaterialTheme.typography.bodySmall)
                    if (runningId != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(enabled = requestedStop == null, onClick = { requestedStop = TaskPhase.PAUSED; job?.cancel() }) { Text("Pause") }
                            TextButton(enabled = requestedStop == null, onClick = { requestedStop = TaskPhase.CANCELLED; job?.cancel() }) { Text("Cancel task") }
                        }
                    }
                    if (tasks.isEmpty()) Text("No tasks yet")
                }
                items(tasks.asReversed(), key = { it.id }) { task ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HorizontalDivider()
                        Text(task.title, style = MaterialTheme.typography.titleSmall)
                        Text("${task.phase.name.lowercase().replaceFirstChar { it.uppercase() }} · ${task.completedSteps} of ${WorkspaceReview.STEPS} steps")
                        Text("Checkpointed active time: ${task.activeMillis / 1000}s · ${if (task.maxRunMinutes == 0) "Until finished" else "${task.maxRunMinutes} min per run"}", style = MaterialTheme.typography.bodySmall)
                        task.reviewNotes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (runningId == null && !editing && task.reviewNotes.isNotEmpty()) TextButton(onClick = {
                            onPrepareResult(WorkspaceReview.resultDraft(task))
                        }) { Text("Add review results to draft") }
                        if (runningId == null && ready && !editing) {
                            when (task.phase) {
                                TaskPhase.QUEUED, TaskPhase.PAUSED, TaskPhase.INTERRUPTED -> {
                                    if (task.title in setOf(WorkspaceReview.TITLE, WorkspaceReview.AI_TITLE)) TextButton(
                                        enabled = task.title != WorkspaceReview.AI_TITLE || canStartAi,
                                        onClick = { start(task) }) {
                                        Text(if (task.phase == TaskPhase.QUEUED) "Start review" else "Resume review")
                                    }
                                    TextButton(onClick = { mutate { queue.transition(task, task.copy(phase = TaskPhase.CANCELLED)) } }) { Text("Cancel task") }
                                }
                                TaskPhase.FAILED, TaskPhase.CANCELLED -> {
                                    TextButton(enabled = tasks.size < 64, onClick = { mutate { queue.retryFailed(task.id, UUID.randomUUID().toString()) } }) { Text("Retry as new task") }
                                    TextButton(onClick = { mutate { queue.removeFinished(task.id) } }) { Text("Remove history entry") }
                                }
                                TaskPhase.COMPLETED -> TextButton(onClick = { mutate { queue.removeFinished(task.id) } }) { Text("Remove history entry") }
                                TaskPhase.RUNNING -> Text("Reopen the app to recover this interrupted task.")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
