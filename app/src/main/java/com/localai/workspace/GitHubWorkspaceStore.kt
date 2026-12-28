package com.localai.workspace

import android.util.AtomicFile
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal data class GitHubWorkspaceSnapshot(val staged: List<GitHubStagedFile> = emptyList(), val context: List<GitHubFile> = emptyList())

internal object GitHubWorkspaceCodec {
    const val MAX_BYTES = 32 * 1024 * 1024
    fun encode(snapshot: GitHubWorkspaceSnapshot): ByteArray {
        validate(snapshot)
        val staged = JSONArray()
        snapshot.staged.forEach { staged.put(JSONObject().put("original", encodeFile(it.original)).put("replacement", it.replacement)) }
        val context = JSONArray()
        snapshot.context.forEach { context.put(encodeFile(it)) }
        return JSONObject().put("version", 1).put("staged", staged).put("context", context)
            .toString().toByteArray(Charsets.UTF_8).also { require(it.size <= MAX_BYTES) { "Workspace is too large" } }
    }
    fun decode(bytes: ByteArray): GitHubWorkspaceSnapshot {
        require(bytes.size <= MAX_BYTES)
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getInt("version") == 1)
        val staged = root.getJSONArray("staged")
        val context = root.getJSONArray("context")
        require(staged.length() <= GITHUB_STAGE_LIMIT && context.length() <= GITHUB_CONTEXT_LIMIT)
        return GitHubWorkspaceSnapshot(
            (0 until staged.length()).map { index -> staged.getJSONObject(index).let { GitHubStagedFile(decodeFile(it.getJSONObject("original")), it.getString("replacement")) } },
            (0 until context.length()).map { decodeFile(context.getJSONObject(it)) }
        ).also { validate(it) }
    }
    private fun encodeFile(file: GitHubFile) = JSONObject()
        .put("repository", file.target.repository).put("branch", file.target.branch)
        .put("path", file.path).put("sha", file.sha ?: JSONObject.NULL).put("text", file.text)
    private fun decodeFile(json: JSONObject) = GitHubFile(
        GitHubTarget(json.getString("repository"), json.getString("branch")),
        json.getString("path"), if (json.isNull("sha")) null else json.getString("sha"), json.getString("text"))
    private fun validate(snapshot: GitHubWorkspaceSnapshot) {
        require(snapshot.staged.size <= GITHUB_STAGE_LIMIT && snapshot.context.size <= GITHUB_CONTEXT_LIMIT)
        fun validateFile(file: GitHubFile) {
            validateGitHubPath(file.path)
            validateGitHubText(file.text)
            require(file.sha == null || file.sha.matches(Regex("[0-9a-fA-F]{40}")))
        }
        var staged = emptyList<GitHubStagedFile>()
        snapshot.staged.forEach { validateFile(it.original); staged = stageGitHubFile(staged, it) }
        require(staged.size == snapshot.staged.size)
        var context = emptyList<GitHubFile>()
        snapshot.context.forEach { validateFile(it); context = addGitHubContext(context, it) }
        require(context.size == snapshot.context.size)
    }
}

/** Explicit staging/context only; never credentials. App-private, excluded from Android backups. */
internal class GitHubWorkspaceStore(directory: File) {
    private val file = AtomicFile(File(directory, "github-workspace-v1.json"))
    @Synchronized fun load(): GitHubWorkspaceSnapshot {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return GitHubWorkspaceSnapshot()
        return file.openRead().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(out.size() + count <= GitHubWorkspaceCodec.MAX_BYTES) { "Saved workspace is too large" }
                out.write(buffer, 0, count)
            }
            GitHubWorkspaceCodec.decode(out.toByteArray())
        }
    }
    @Synchronized fun save(snapshot: GitHubWorkspaceSnapshot) {
        val bytes = GitHubWorkspaceCodec.encode(snapshot)
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }
}
