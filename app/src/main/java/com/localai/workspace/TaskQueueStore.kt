package com.localai.workspace

import android.util.AtomicFile
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Local queue only. Recovery never dispatches external operations. */
internal class TaskQueueStore(directory: File) {
    private val file = AtomicFile(File(directory, "task-queue-v1.json"))

    @Synchronized fun load(): List<TaskCheckpoint> = read().map { it.recovered() }

    @Synchronized fun enqueue(task: TaskCheckpoint) {
        require(task.phase == TaskPhase.QUEUED && task.completedSteps == 0)
        val tasks = read()
        require(tasks.size < 64) { "Task queue is full" }
        require(tasks.none { it.id == task.id }) { "Task already exists" }
        write(tasks + task)
    }

    @Synchronized fun removeFinished(id: String) {
        val tasks = read()
        val task = tasks.single { it.id == id }
        require(task.phase == TaskPhase.COMPLETED || task.phase == TaskPhase.FAILED)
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
                TaskPhase.valueOf(item.getString("phase")), item.getInt("completedSteps"))
        }
        require(tasks.map { it.id }.distinct().size == tasks.size)
        return tasks
    }

    private fun write(tasks: List<TaskCheckpoint>) {
        val array = JSONArray()
        tasks.forEach {
            array.put(JSONObject().put("id", it.id).put("title", it.title)
                .put("phase", it.phase.name).put("completedSteps", it.completedSteps))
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
