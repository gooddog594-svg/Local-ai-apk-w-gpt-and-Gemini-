package com.localai.workspace

import android.util.AtomicFile
import java.io.File
import org.json.JSONObject

internal enum class TaskPhase { QUEUED, RUNNING, PAUSED, INTERRUPTED, COMPLETED, FAILED }

internal data class TaskCheckpoint(val id: String, val title: String, val phase: TaskPhase, val completedSteps: Int) {
    init {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,80}")))
        require(title.isNotBlank() && title.length <= 200)
        require(completedSteps >= 0)
    }
    fun recovered() = if (phase == TaskPhase.RUNNING) copy(phase = TaskPhase.INTERRUPTED) else this
}

/** Single durable checkpoint; never automatically repeats an external operation. */
internal class TaskCheckpointStore(directory: File) {
    private val file = AtomicFile(File(directory, "task-checkpoint-v1.json"))

    @Synchronized fun save(task: TaskCheckpoint) {
        val bytes = JSONObject().put("version", 1).put("id", task.id)
            .put("title", task.title).put("phase", task.phase.name)
            .put("completedSteps", task.completedSteps).toString().toByteArray(Charsets.UTF_8)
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
        require(readStored() == expected || readStored()?.recovered() == expected) { "Task checkpoint changed; reload before continuing" }
        require(next.id == expected.id && next.title == expected.title)
        require(next.completedSteps >= expected.completedSteps)
        val allowed = when (expected.phase) {
            TaskPhase.QUEUED -> setOf(TaskPhase.RUNNING, TaskPhase.PAUSED, TaskPhase.FAILED)
            TaskPhase.RUNNING -> setOf(TaskPhase.RUNNING, TaskPhase.PAUSED, TaskPhase.COMPLETED, TaskPhase.FAILED)
            TaskPhase.PAUSED, TaskPhase.INTERRUPTED -> setOf(TaskPhase.RUNNING, TaskPhase.FAILED)
            TaskPhase.COMPLETED, TaskPhase.FAILED -> emptySet()
        }
        require(next.phase in allowed) { "Invalid task phase transition" }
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
            TaskPhase.valueOf(json.getString("phase")), json.getInt("completedSteps"))
    }
}
