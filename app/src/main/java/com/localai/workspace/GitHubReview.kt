package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject

internal const val GITHUB_STAGE_LIMIT = 8
internal const val GITHUB_CONTEXT_LIMIT = 4
internal data class GitHubStagedFile(val original: GitHubFile, val replacement: String)
internal data class GitHubReviewBranch(val target: GitHubTarget, val branch: String, val commitSha: String)

internal data class GitHubPullRequest(val repository: String, val number: Int) {
    val url: String get() = "https://github.com/$repository/pull/$number"
}

internal fun stageGitHubFile(existing: List<GitHubStagedFile>, change: GitHubStagedFile): List<GitHubStagedFile> {
    validateGitHubPath(change.original.path)
    validateGitHubText(change.replacement)
    require(change.original.sha == null || change.original.text != change.replacement) { "No changes to stage" }
    require(existing.all { it.original.target == change.original.target }) { "Stage changes for one repository and branch at a time" }
    val next = existing.filterNot { it.original.path == change.original.path } + change
    require(next.size <= GITHUB_STAGE_LIMIT) { "Stage at most $GITHUB_STAGE_LIMIT files" }
    return next
}

internal fun addGitHubContext(existing: List<GitHubFile>, file: GitHubFile): List<GitHubFile> {
    val next = existing.filterNot { it.target == file.target && it.path == file.path } + file
    require(next.size <= GITHUB_CONTEXT_LIMIT) { "Choose at most $GITHUB_CONTEXT_LIMIT files" }
    return next
}

/** Explicitly bounded code excerpts; never send credentials or the whole repository automatically. */
internal fun githubContextDraft(files: List<GitHubFile>, maxChars: Int = 4000): String {
    require(files.isNotEmpty() && files.size <= GITHUB_CONTEXT_LIMIT && maxChars >= 256)
    val each = maxChars / files.size
    return files.joinToString("\n\n") { file ->
        val header = "${file.target.repository} · ${file.target.branch}\nFile: ${file.path}\n"
        val marker = "\n[Excerpt truncated]"
        val available = (each - header.length - marker.length - 2).coerceAtLeast(0)
        val excerpt = file.text.take(available)
        (header + excerpt + if (excerpt.length < file.text.length) marker else "").take(each - 2)
    }
}

internal data class GitHubDiffPreview(val removed: List<String>, val added: List<String>, val omitted: Boolean)
internal fun githubDiffPreview(original: String, replacement: String, maxLines: Int = 12): GitHubDiffPreview {
    require(maxLines in 1..100)
    val a = original.split('\n')
    val b = replacement.split('\n')
    var prefix = 0
    while (prefix < minOf(a.size, b.size) && a[prefix] == b[prefix]) prefix++
    var suffix = 0
    while (suffix < minOf(a.size - prefix, b.size - prefix) &&
        a[a.lastIndex - suffix] == b[b.lastIndex - suffix]) suffix++
    val removed = a.subList(prefix, a.size - suffix)
    val added = b.subList(prefix, b.size - suffix)
    return GitHubDiffPreview(removed.take(maxLines).map { it.take(240) }, added.take(maxLines).map { it.take(240) },
        removed.size > maxLines || added.size > maxLines || (removed + added).any { it.length > 240 })
}

/** Publish one commit to a NEW review branch; never move or force-push the source branch. */
internal class GitHubReviewPublisher(private val transport: GitHubTransport) {
    fun publish(changes: List<GitHubStagedFile>, branchName: String, message: String): GitHubReviewBranch {
        require(changes.isNotEmpty() && changes.size <= GITHUB_STAGE_LIMIT)
        val target = changes.first().original.target
        require(changes.all { it.original.target == target }) { "Changes must belong to one source branch" }
        val review = GitHubTarget(target.repository, branchName)
        require(review.branch != target.branch) { "Use a new review branch" }
        require(message.isNotBlank() && message.length <= 250) { "Enter a commit message" }
        require(changes.map { it.original.path }.distinct().size == changes.size) { "Duplicate staged path" }
        for (change in changes) {
            validateGitHubPath(change.original.path)
            validateGitHubText(change.replacement)
            require(change.original.sha == null || change.original.text != change.replacement) { "No changes to commit" }
            require(changes.none { other -> other != change && other.original.path.startsWith(change.original.path + "/") }) { "Conflicting file and directory paths" }
        }
        val base = "/repos/${target.repository}/git"
        val refPath = "$base/ref/heads/" + target.branch.split('/').joinToString("/") { encodeGitHubComponent(it) }
        fun head(): String = sha(JSONObject(transport.request("GET", refPath)).getJSONObject("object").getString("sha"))
        val parent = head()
        val treeSha = sha(JSONObject(transport.request("GET", "$base/commits/$parent")).getJSONObject("tree").getString("sha"))
        val cache = mutableMapOf<String, JSONArray>()
        fun tree(id: String): JSONArray = cache.getOrPut(id) {
            val result = JSONObject(transport.request("GET", "$base/trees/$id"))
            check(!result.optBoolean("truncated")) { "Repository tree is too large to verify safely" }
            result.getJSONArray("tree")
        }
        fun findPath(path: String): JSONObject? {
            var id = treeSha
            val parts = path.split('/')
            for ((index, part) in parts.withIndex()) {
                val entries = tree(id)
                val entry = (0 until entries.length()).asSequence().map { entries.getJSONObject(it) }
                    .firstOrNull { it.getString("path") == part } ?: return null
                if (index == parts.lastIndex) return entry
                require(entry.getString("type") == "tree") { "Path traverses a non-directory: $path" }
                id = sha(entry.getString("sha"))
            }
            return null
        }
        val entries = JSONArray()
        for (change in changes) {
            val original = change.original
            val current = findPath(original.path)
            val mode = if (original.sha == null) {
                check(current == null) { "File already exists: ${original.path}" }
                "100644"
            } else {
                check(current != null && current.getString("sha") == original.sha) { "File changed remotely: ${original.path}. Pull again before staging." }
                require(current.getString("type") == "blob" && current.getString("mode") in listOf("100644", "100755")) { "Only regular text files can be changed" }
                current.getString("mode")
            }
            entries.put(JSONObject().put("path", original.path).put("mode", mode).put("type", "blob").put("content", change.replacement))
        }
        val newTree = sha(JSONObject(transport.request("POST", "$base/trees", JSONObject().put("base_tree", treeSha).put("tree", entries))).getString("sha"))
        val commit = sha(JSONObject(transport.request("POST", "$base/commits", JSONObject().put("message", message.trim())
            .put("tree", newTree).put("parents", JSONArray().put(parent)))).getString("sha"))
        check(head() == parent) { "Source branch changed while preparing the commit. Pull again." }
        val result = JSONObject(transport.request("POST", "$base/refs", JSONObject().put("ref", "refs/heads/${review.branch}").put("sha", commit)))
        check(result.getString("ref") == "refs/heads/${review.branch}" && result.getJSONObject("object").getString("sha") == commit) { "Could not verify the published branch" }
        return GitHubReviewBranch(target, review.branch, commit)
    }

    fun openPullRequest(review: GitHubReviewBranch, title: String, body: String, draft: Boolean = true): GitHubPullRequest {
        val target = review.target
        val head = GitHubTarget(target.repository, review.branch)
        require(head.branch != target.branch) { "Review branch must differ from the source branch" }
        require(title.isNotBlank() && title.length <= 250) { "Enter a pull request title" }
        require(body.length <= 10000) { "Pull request description is too long" }
        val path = "/repos/${target.repository}/git/ref/heads/" + head.branch.split('/').joinToString("/") { encodeGitHubComponent(it) }
        val actual = sha(JSONObject(transport.request("GET", path)).getJSONObject("object").getString("sha"))
        check(actual == sha(review.commitSha)) { "Review branch changed remotely; inspect it on GitHub before opening a pull request." }
        val payload = JSONObject().put("head", head.branch).put("base", target.branch)
            .put("title", title.trim()).put("body", body).put("draft", draft)
        val result = JSONObject(transport.request("POST", "/repos/${target.repository}/pulls", payload))
        val number = result.getInt("number")
        check(number > 0) { "Invalid pull request number" }
        return GitHubPullRequest(target.repository, number)
    }

    private fun sha(value: String): String {
        require(value.matches(Regex("[0-9a-fA-F]{40}"))) { "Invalid Git revision" }
        return value
    }
}

/** Check that a context excerpt actually contains the original full Git blob before staging AI edits. */
internal fun githubBlobSha(text: String): String {
    val bytes = validateGitHubText(text)
    val digest = java.security.MessageDigest.getInstance("SHA-1")
    digest.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
    return digest.digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

internal fun githubFullContextFits(files: List<GitHubFile>, maxChars: Int = 4000): Boolean {
    if (files.isEmpty() || files.size > GITHUB_CONTEXT_LIMIT) return false
    val each = maxChars / files.size
    return files.all { file ->
        val header = "${file.target.repository} · ${file.target.branch}\nFile: ${file.path}\n"
        file.text.length <= (each - header.length - "\n[Excerpt truncated]".length - 2).coerceAtLeast(0)
    }
}

/** Only existing selected files may be changed; no inferred paths, commands or automatic network writes. */
internal fun githubChangesFromReply(reply: String, context: List<GitHubFile>, staged: List<GitHubStagedFile>): List<GitHubStagedFile> {
    val block = githubReplacementFromReply(reply) ?: throw IllegalArgumentException("Expected one complete fenced JSON block")
    val root = JSONObject(block)
    require(root.keys().asSequence().toSet() == setOf("changes")) { "Expected a JSON object containing only changes" }
    val changes = root.getJSONArray("changes")
    require(changes.length() in 1..GITHUB_CONTEXT_LIMIT) { "Select up to $GITHUB_CONTEXT_LIMIT file changes" }
    require(context.isNotEmpty() && context.map { it.target }.distinct().size == 1) { "Select context from one repository branch" }
    require(githubFullContextFits(context)) { "Selected files exceed the full AI context budget. Use fewer or smaller files." }
    val result = mutableListOf<GitHubStagedFile>()
    var combined = staged
    for (i in 0 until changes.length()) {
        val item = changes.getJSONObject(i)
        require(item.keys().asSequence().toSet() == setOf("path", "content")) { "Each change must contain only path and content" }
        val path = item.getString("path")
        val original = context.singleOrNull { it.path == path } ?: throw IllegalArgumentException("File is not in selected context: $path")
        require(original.sha != null && original.sha.equals(githubBlobSha(original.text), ignoreCase = true)) {
            "Pull the complete original file and add it to context again: $path"
        }
        require(combined.none { it.original.target == original.target && it.original.path == path }) { "Remove the existing staged change before applying another: $path" }
        val replacement = item.getString("content")
        val change = GitHubStagedFile(original, replacement)
        combined = stageGitHubFile(combined, change)
        result.add(change)
    }
    return result
}
