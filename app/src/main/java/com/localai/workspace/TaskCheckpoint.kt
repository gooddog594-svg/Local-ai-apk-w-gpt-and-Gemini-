package com.localai.workspace

import android.util.AtomicFile
import java.io.File
import org.json.JSONObject

internal enum class TaskPhase { QUEUED, RUNNING, PAUSED, INTERRUPTED, COMPLETED, FAILED, CANCELLED }

internal data class TaskCheckpoint(val id: String, val title: String, val phase: TaskPhase, val completedSteps: Int,
    val reviewFingerprint: String? = null, val reviewNotes: List<String> = emptyList(),
    val maxRunMinutes: Int = 0, val activeMillis: Long = 0) {
    init {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,80}")))
        require(title.isNotBlank() && title.length <= 200)
        require(completedSteps >= 0)
        require(maxRunMinutes in listOf(0, 5, 15, 30, 60, 90, 180, 360) && activeMillis in 0..31_536_000_000L)
        require(reviewFingerprint == null || reviewFingerprint.matches(Regex("[0-9a-f]{64}")))
        require(reviewNotes.size <= 4 && reviewNotes.all { it.length <= 500 })
        require(reviewFingerprint != null || reviewNotes.isEmpty())
        require(reviewFingerprint == null || completedSteps == reviewNotes.size)
    }
    fun recovered() = if (phase == TaskPhase.RUNNING) copy(phase = TaskPhase.INTERRUPTED) else this

    fun validateSuccessor(next: TaskCheckpoint) {
        require(next.id == id && next.title == title)
        require(next.completedSteps >= completedSteps)
        require(next.maxRunMinutes == maxRunMinutes && next.activeMillis >= activeMillis)
        require(reviewFingerprint == null || next.reviewFingerprint == reviewFingerprint)
        require(next.reviewNotes.take(reviewNotes.size) == reviewNotes)
        val allowed = when (phase) {
            TaskPhase.QUEUED -> setOf(TaskPhase.RUNNING, TaskPhase.PAUSED, TaskPhase.FAILED, TaskPhase.CANCELLED)
            TaskPhase.RUNNING -> setOf(TaskPhase.RUNNING, TaskPhase.PAUSED, TaskPhase.COMPLETED, TaskPhase.FAILED, TaskPhase.CANCELLED)
            TaskPhase.PAUSED, TaskPhase.INTERRUPTED -> setOf(TaskPhase.RUNNING, TaskPhase.FAILED, TaskPhase.CANCELLED)
            TaskPhase.COMPLETED, TaskPhase.FAILED, TaskPhase.CANCELLED -> emptySet()
        }
        require(next.phase in allowed) { "Invalid task phase transition" }
        if (next.reviewFingerprint != null && next.phase == TaskPhase.COMPLETED) {
            require(next.completedSteps == WorkspaceReview.STEPS) { "Review is not finished" }
        }
    }
}

/** Single durable checkpoint; never automatically repeats an external operation. */
internal class TaskCheckpointStore(directory: File) {
    private val file = AtomicFile(File(directory, "task-checkpoint-v1.json"))

    @Synchronized fun save(task: TaskCheckpoint) {
        val bytes = JSONObject().put("version", 1).put("id", task.id)
            .put("title", task.title).put("phase", task.phase.name)
            .put("completedSteps", task.completedSteps)
            .put("reviewFingerprint", task.reviewFingerprint ?: JSONObject.NULL)
            .put("reviewNotes", org.json.JSONArray(task.reviewNotes))
            .put("maxRunMinutes", task.maxRunMinutes).put("activeMillis", task.activeMillis).toString().toByteArray(Charsets.UTF_8)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }

    /** Persist a transition only if the caller still owns the expected checkpoint. */
    @Synchronized fun transition(expected: TaskCheckpoint, next: TaskCheckpoint): TaskCheckpoint {
        val stored = readStored()
        require(stored == expected || stored?.recovered() == expected) { "Task checkpoint changed; reload before continuing" }
        expected.validateSuccessor(next)
        save(next)
        return next
    }

    @Synchronized fun load(): TaskCheckpoint? = readStored()?.recovered()

    private fun readStored(): TaskCheckpoint? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val bytes = file.openRead().use { input ->
            val buffer = ByteArray(8193)
            var count = 0
            while (count < buffer.size) {
                val read = input.read(buffer, count, buffer.size - count)
                if (read < 0) break
                count += read
            }
            require(count <= 8192) { "Task checkpoint exceeds size limit" }
            buffer.copyOf(count)
        }
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        require(json.getInt("version") == 1)
        return TaskCheckpoint(json.getString("id"), json.getString("title"),
            TaskPhase.valueOf(json.getString("phase")), json.getInt("completedSteps"),
            if (json.isNull("reviewFingerprint")) null else json.getString("reviewFingerprint"),
            json.optJSONArray("reviewNotes")?.let { notes -> (0 until notes.length()).map { notes.getString(it) } } ?: emptyList(),
            json.optInt("maxRunMinutes", 0), json.optLong("activeMillis", 0))
    }
}
