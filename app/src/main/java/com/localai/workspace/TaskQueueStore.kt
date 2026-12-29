package com.localai.workspace

import android.util.AtomicFile
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Local queue only. Recovery never dispatches external operations. */
internal class TaskQueueStore(directory: File) {
    companion object {
        private val stores = mutableMapOf<File, TaskQueueStore>()
        @Synchronized fun get(directory: File): TaskQueueStore =
            stores.getOrPut(directory.canonicalFile) { TaskQueueStore(directory.canonicalFile) }
    }

    private val file = AtomicFile(File(directory, "task-queue-v1.json"))

    @Synchronized fun load(): List<TaskCheckpoint> = read()

    @Synchronized fun enqueue(task: TaskCheckpoint) {
        require(task.phase == TaskPhase.QUEUED && task.completedSteps == 0)
        val tasks = read()
        require(tasks.size < 64) { "Task queue is full" }
        require(tasks.none { it.id == task.id }) { "Task already exists" }
        write(tasks + task)
    }

    /** Explicit recovery at startup; never replays a task. */
    @Synchronized fun recoverInterrupted(): List<TaskCheckpoint> {
        val tasks = read()
        val recovered = tasks.map { it.recovered() }
        if (tasks != recovered) write(recovered)
        return recovered
    }

    /** Compare-and-set progress for a single task; stale workers cannot overwrite newer state. */
    @Synchronized fun transition(expected: TaskCheckpoint, next: TaskCheckpoint): TaskCheckpoint {
        val tasks = read()
        val index = tasks.indexOfFirst { it.id == expected.id }
        require(index >= 0 && tasks[index] == expected) { "Task changed; reload before continuing" }
        require(next.id == expected.id && next.title == expected.title)
        require(next.completedSteps >= expected.completedSteps)
        require(expected.reviewFingerprint == null || next.reviewFingerprint == expected.reviewFingerprint)
        require(next.reviewNotes.take(expected.reviewNotes.size) == expected.reviewNotes)
        val allowed = when (expected.phase) {
            TaskPhase.QUEUED -> setOf(TaskPhase.RUNNING, TaskPhase.PAUSED, TaskPhase.FAILED, TaskPhase.CANCELLED)
            TaskPhase.RUNNING -> setOf(TaskPhase.RUNNING, TaskPhase.PAUSED, TaskPhase.COMPLETED, TaskPhase.FAILED, TaskPhase.CANCELLED)
            TaskPhase.PAUSED, TaskPhase.INTERRUPTED -> setOf(TaskPhase.RUNNING, TaskPhase.FAILED, TaskPhase.CANCELLED)
            TaskPhase.COMPLETED, TaskPhase.FAILED, TaskPhase.CANCELLED -> emptySet()
        }
        require(next.phase in allowed) { "Invalid task phase transition" }
        if (next.phase == TaskPhase.RUNNING) {
            require(tasks.none { it.id != next.id && it.phase == TaskPhase.RUNNING }) {
                "Another task is running"
            }
        }
        write(tasks.toMutableList().apply { set(index, next) })
        return next
    }

    /** Retry creates a new identity; previous progress is retained as history. */
    @Synchronized fun retryFailed(id: String, newId: String): TaskCheckpoint {
        val tasks = read()
        val previous = tasks.single { it.id == id }
        require(previous.phase in setOf(TaskPhase.FAILED, TaskPhase.CANCELLED)) { "Only failed or cancelled tasks can be retried" }
        val next = TaskCheckpoint(newId, previous.title, TaskPhase.QUEUED, 0)
        enqueue(next)
        return next
    }

    @Synchronized fun removeFinished(id: String) {
        val tasks = read()
        val task = tasks.single { it.id == id }
        require(task.phase in setOf(TaskPhase.COMPLETED, TaskPhase.FAILED, TaskPhase.CANCELLED))
        write(tasks.filterNot { it.id == id })
    }

    private fun read(): List<TaskCheckpoint> {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return emptyList()
        val bytes = file.openRead().use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= 262144) { "Task queue exceeds size limit" }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        val root = JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
        require(root.getInt("version") == 1)
        val array = root.getJSONArray("tasks")
        require(array.length() <= 64)
        val tasks = (0 until array.length()).map {
            val item = array.getJSONObject(it)
            TaskCheckpoint(item.getString("id"), item.getString("title"),
                TaskPhase.valueOf(item.getString("phase")), item.getInt("completedSteps"),
                if (item.isNull("reviewFingerprint")) null else item.getString("reviewFingerprint"),
                item.optJSONArray("reviewNotes")?.let { notes -> (0 until notes.length()).map { notes.getString(it) } } ?: emptyList())
        }
        require(tasks.map { it.id }.distinct().size == tasks.size)
        return tasks
    }

    private fun write(tasks: List<TaskCheckpoint>) {
        val array = JSONArray()
        tasks.forEach {
            array.put(JSONObject().put("id", it.id).put("title", it.title)
                .put("phase", it.phase.name).put("completedSteps", it.completedSteps)
                .put("reviewFingerprint", it.reviewFingerprint ?: JSONObject.NULL)
                .put("reviewNotes", JSONArray(it.reviewNotes)))
        }
        val bytes = JSONObject().put("version", 1).put("tasks", array).toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= 262144)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }
}
