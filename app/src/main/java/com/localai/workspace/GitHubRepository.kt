package com.localai.workspace

import java.net.URLEncoder
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import org.json.JSONArray

internal const val GITHUB_FILE_LIMIT = 256 * 1024
private const val RESPONSE_LIMIT = 2 * 1024 * 1024

internal data class GitHubTarget(val repository: String, val branch: String) {
    init {
        val parts = repository.split('/')
        require(parts.size == 2 && parts.all { it.matches(Regex("[A-Za-z0-9_.-]{1,100}")) && it !in listOf(".", "..") }) {
            "Enter owner/repository (without a URL)"
        }
        require(branch.length in 1..200 && branch.none { it.isWhitespace() || it.isISOControl() } &&
            branch.split('/').all { it.isNotEmpty() && it != "." && it != ".." } &&
            !branch.contains("..") && !branch.contains("@{") &&
            branch != "@" && !branch.startsWith("-") && !branch.endsWith(".") &&
            branch.split('/').none { it.startsWith(".") || it.endsWith(".lock") } &&
            branch.none { it in "~^:?*[\\" }) { "Enter a valid branch name" }
    }

    private val base get() = "/repos/$repository/contents"
    fun contentsPath(path: String, includeRef: Boolean): String {
        validateGitHubPath(path, allowRoot = true)
        val suffix = if (path.isEmpty()) "" else "/" + path.split('/').joinToString("/") { encodeGitHubComponent(it) }
        return base + suffix + if (includeRef) "?ref=" + encodeGitHubComponent(branch) else ""
    }
}

internal fun encodeGitHubComponent(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

internal fun validateGitHubPath(path: String, allowRoot: Boolean = false) {
    if (path.isEmpty() && allowRoot) return
    require(path.length in 1..512 && path.split('/').all {
        it.isNotEmpty() && it != "." && it != ".." && !it.equals(".git", true)
    } && path.none { it.isISOControl() || it == '\\' }) { "Enter a valid repository-relative path" }
}

internal fun validateGitHubText(text: String): ByteArray {
    require(!text.contains('\u0000')) { "Binary files are not supported" }
    val bytes = text.toByteArray(Charsets.UTF_8)
    require(bytes.size <= GITHUB_FILE_LIMIT) { "Text file exceeds the 256 KiB editor limit" }
    return bytes
}

internal data class GitHubFile(val target: GitHubTarget, val path: String, val sha: String?, val text: String)
internal data class GitHubEntry(val name: String, val path: String, val directory: Boolean)
internal data class GitHubCommit(val sha: String, val file: GitHubFile)
internal data class GitHubBranchInfo(val name: String, val protected: Boolean)
internal data class GitHubCommitInfo(val sha: String, val title: String)
internal data class GitHubPrDetails(val number: Int, val title: String, val body: String, val state: String, val draft: Boolean, val base: String, val head: String, val headSha: String, val mergeable: Boolean?, val changedFiles: Int, val baseSha: String? = null)
internal data class GitHubPrFile(val path: String, val status: String, val added: Int, val removed: Int, val patch: String?)
internal data class GitHubPrInfo(val number: Int, val title: String, val draft: Boolean)
internal data class GitHubPathSearch(val paths: List<String>, val incomplete: Boolean)
internal data class GitHubJobStep(val name: String, val status: String, val conclusion: String?)
internal data class GitHubJobInfo(val id: Long, val name: String, val status: String, val conclusion: String?, val steps: List<GitHubJobStep>)
internal data class GitHubRunInfo(val id: Long, val name: String, val status: String, val conclusion: String?)

internal data class RunArtifact(val id: Long, val name: String, val bytes: Long, val expired: Boolean)
internal data class RunArtifacts(val items: List<RunArtifact>, val more: Boolean)
internal data class GitHubReleaseAsset(val name: String, val bytes: Long, val sha256: String? = null)
internal data class GitHubReleaseInfo(val id: Long, val tag: String, val name: String, val prerelease: Boolean, val assets: List<GitHubReleaseAsset>)
internal data class GitHubIssueInfo(val number: Int, val title: String, val body: String)

internal interface GitHubTransport {
    fun request(method: String, path: String, body: JSONObject? = null): String
}

/** Fixed HTTPS origin, no redirects or logging of headers, tokens or file content. */
internal fun validateGitHubOperation(method: String, networkAllowed: Boolean, writesAllowed: Boolean) {
    require(method in listOf("GET", "PUT", "POST"))
    check(networkAllowed) { "Offline-only mode blocks GitHub network requests" }
    check(method == "GET" || writesAllowed) { "Read-only GitHub mode blocks remote writes" }
}

internal class GitHubHttpsTransport(private val token: String?, private val networkAllowed: Boolean = true, private val writesAllowed: Boolean = true) : GitHubTransport {
    override fun request(method: String, path: String, body: JSONObject?): String {
        validateGitHubOperation(method, networkAllowed, writesAllowed)
        require(path.startsWith("/repos/") && !path.startsWith("//"))
        require(token == null || token.length <= 512 && token.none { it.isWhitespace() || it.isISOControl() }) {
            "Invalid GitHub token"
        }
        val connection = URL("https://api.github.com$path").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.requestMethod = method
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", "LocalAI-Android")
            if (!token.isNullOrBlank()) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            check(code in 200..299) {
                when (code) {
                    401 -> "GitHub rejected the credential"
                    403 -> "GitHub denied access or rate-limited the request"
                    404 -> "Repository, branch or file not found, or access denied"
                    409, 422 -> when {
                        path.endsWith("/dispatches") -> "GitHub rejected the workflow dispatch. Check for workflow_dispatch, required inputs and branch availability."
                        path.endsWith("/cancel") -> "GitHub rejected cancellation. Refresh the run before taking another action."
                        else -> "GitHub rejected the commit (conflict, existing file, or branch protection). Pull again before retrying."
                    }
                    429 -> "GitHub rate limit reached"
                    else -> "GitHub request failed (HTTP $code)"
                }
            }
            if (code == 204) return ""
            return connection.inputStream.use { input ->
                val result = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException("GitHub request cancelled")
                    val count = input.read(buffer)
                    if (count < 0) break
                    check(result.size() + count <= RESPONSE_LIMIT) { "GitHub response too large" }
                    result.write(buffer, 0, count)
                }
                result.toString("UTF-8")
            }
        } finally {
            connection.disconnect()
        }
    }
}

internal class GitHubRepository(private val transport: GitHubTransport) {
    /** Read repository identity and permissions without performing a write. */
    fun repositoryAccess(repository: String): String {
        val target = GitHubTarget(repository, "main")
        val item = JSONObject(transport.request("GET", "/repos/${target.repository}"))
        val permissions = item.optJSONObject("permissions")
        val access = when {
            permissions == null -> "Permissions not reported"
            permissions.optBoolean("admin") -> "Admin access"
            permissions.optBoolean("push") -> "Repository write access"
            permissions.optBoolean("pull") -> "Read access"
            else -> "Access not confirmed"
        }
        return access + if (item.optBoolean("archived")) " · archived (read-only)" else ""
    }

    fun defaultBranch(repository: String): String {
        val target = GitHubTarget(repository, "main")
        val branch = JSONObject(transport.request("GET", "/repos/${target.repository}")).getString("default_branch")
        return GitHubTarget(repository, branch).branch
    }

    fun branches(repository: String): List<GitHubBranchInfo> {
        val target = GitHubTarget(repository, "main")
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/branches?per_page=100"))
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            GitHubBranchInfo(GitHubTarget(repository, item.getString("name")).branch, item.optBoolean("protected"))
        }
    }

    /** Create a branch from the exact revision read from the selected source branch. */
    fun createBranch(source: GitHubTarget, name: String): GitHubTarget {
        val destination = GitHubTarget(source.repository, name)
        require(destination.branch != source.branch) { "Choose a different branch name" }
        val base = "/repos/${source.repository}/git"
        val ref = "$base/ref/heads/" + source.branch.split('/').joinToString("/") { encodeGitHubComponent(it) }
        val sha = checkedSha(JSONObject(transport.request("GET", ref)).getJSONObject("object").getString("sha"))
        val result = JSONObject(transport.request("POST", "$base/refs", JSONObject()
            .put("ref", "refs/heads/${destination.branch}").put("sha", sha)))
        check(result.getString("ref") == "refs/heads/${destination.branch}" &&
            checkedSha(result.getJSONObject("object").getString("sha")) == sha) { "Unexpected branch creation response; refresh branches" }
        return destination
    }

    private fun branchRevision(target: GitHubTarget): String {
        val path = "/repos/${target.repository}/git/ref/heads/" +
            target.branch.split('/').joinToString("/") { encodeGitHubComponent(it) }
        val ref = JSONObject(transport.request("GET", path))
        require(ref.getString("ref") == "refs/heads/${target.branch}") { "Unexpected branch reference" }
        val targetObject = ref.getJSONObject("object")
        require(targetObject.getString("type") == "commit")
        return checkedSha(targetObject.getString("sha"))
    }

    /** Resolve both refs before comparing; the comparison endpoint uses only immutable revisions. */
    fun compareBranches(base: GitHubTarget, headBranch: String): GitHubBranchComparison {
        val head = GitHubTarget(base.repository, headBranch)
        require(base.branch != head.branch) { "Choose another branch" }
        val baseSha = branchRevision(base)
        val headSha = branchRevision(head)
        val result = JSONObject(transport.request("GET", "/repos/${base.repository}/compare/$baseSha...$headSha?per_page=30"))
        check(checkedSha(result.getJSONObject("base_commit").getString("sha")).equals(baseSha, ignoreCase = true)) {
            "Unexpected comparison base"
        }
        val mergeBase = checkedSha(result.getJSONObject("merge_base_commit").getString("sha"))
        val status = result.getString("status")
        require(status in setOf("ahead", "behind", "diverged", "identical"))
        val ahead = result.getInt("ahead_by")
        val behind = result.getInt("behind_by")
        val total = result.getInt("total_commits")
        require(ahead >= 0 && behind >= 0 && total >= 0)
        val commits = result.getJSONArray("commits")
        require(commits.length() <= total && commits.length() <= 30)
        val revisions = (0 until commits.length()).map { i ->
            val item = commits.getJSONObject(i)
            GitHubCommitInfo(checkedSha(item.getString("sha")),
                item.getJSONObject("commit").getString("message").lineSequence().firstOrNull().orEmpty().take(200))
        }
        require(revisions.map { it.sha.lowercase(java.util.Locale.ROOT) }.distinct().size == revisions.size)
        if (ahead > 0 && revisions.isNotEmpty() && revisions.size == total) {
            check(revisions.last().sha.equals(headSha, ignoreCase = true)) { "Unexpected comparison head" }
        }
        val files = result.optJSONArray("files")
        return GitHubBranchComparison(base, head, baseSha, headSha, mergeBase, status, ahead, behind,
            total, revisions, files?.length(), files?.let(::patchFiles).orEmpty())
    }

    fun recentCommits(target: GitHubTarget): List<GitHubCommitInfo> {
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/commits?per_page=20&sha=" + encodeGitHubComponent(target.branch)))
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            GitHubCommitInfo(checkedSha(item.getString("sha")), item.getJSONObject("commit").getString("message").lineSequence().firstOrNull().orEmpty().take(200))
        }
    }

    fun openPullRequests(target: GitHubTarget): List<GitHubPrInfo> {
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/pulls?state=open&per_page=20&base=" + encodeGitHubComponent(target.branch)))
        return (0 until array.length()).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val number = item.getInt("number")
            if (number <= 0) null else GitHubPrInfo(number, item.getString("title").take(200), item.optBoolean("draft"))
        }
    }

    fun pullRequestDetails(target: GitHubTarget, number: Int): GitHubPrDetails {
        require(number > 0)
        val item = JSONObject(transport.request("GET", "/repos/${target.repository}/pulls/$number"))
        require(item.getInt("number") == number)
        val head = item.getJSONObject("head")
        val base = item.getJSONObject("base")
        return GitHubPrDetails(number, item.getString("title").take(200),
            if (item.isNull("body")) "" else item.optString("body").take(5000),
            item.getString("state"), item.optBoolean("draft"),
            base.getString("ref"), head.getString("ref"), checkedSha(head.getString("sha")),
            if (item.isNull("mergeable")) null else item.getBoolean("mergeable"), item.optInt("changed_files", 0),
            if (base.isNull("sha")) null else checkedSha(base.getString("sha")))
    }

    // GitHub's files endpoint takes a PR number, so check both refs around the read.
    fun reviewSnapshot(target: GitHubTarget, number: Int): Pair<GitHubPrDetails, List<GitHubPrFile>> {
        val before = pullRequestDetails(target, number)
        val files = pullRequestFiles(target, number)
        val after = pullRequestDetails(target, number)
        check(before.baseSha != null && before.baseSha == after.baseSha &&
            before.headSha == after.headSha && before.base == target.branch &&
            after.base == target.branch && before.changedFiles == after.changedFiles) {
            "Pull request changed during review. Refresh the pull request list."
        }
        return after to files
    }

    fun mergePullRequest(target: GitHubTarget, reviewed: GitHubPrDetails): String {
        val current = pullRequestDetails(target, reviewed.number)
        check(current.state == "open" && !current.draft && current.mergeable == true &&
            current.headSha == reviewed.headSha && current.baseSha == reviewed.baseSha && current.base == reviewed.base &&
            current.base == target.branch) { "Pull request changed or is not ready. Refresh before merging." }
        val result = JSONObject(transport.request("PUT", "/repos/${target.repository}/pulls/${current.number}/merge",
            JSONObject().put("sha", current.headSha).put("merge_method", "merge")))
        check(result.optBoolean("merged")) { "GitHub did not merge the pull request" }
        return checkedSha(result.getString("sha"))
    }

    fun pullRequestFiles(target: GitHubTarget, number: Int): List<GitHubPrFile> {
        require(number > 0)
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/pulls/$number/files?per_page=30"))
        return patchFiles(array)
    }

    /** Check evidence for a specific reviewed head, not the currently selected branch. */
    fun commitChecks(target: GitHubTarget, revision: String): GitHubCommitChecks {
        val sha = checkedSha(revision)
        val result = JSONObject(transport.request("GET", "/repos/${target.repository}/commits/$sha/check-runs?filter=latest&per_page=30"))
        return GitHubCommitChecks.parse(sha, result)
    }

    fun commitFiles(target: GitHubTarget, revision: String): List<GitHubPrFile> {
        val sha = checkedSha(revision)
        val result = JSONObject(transport.request("GET", "/repos/${target.repository}/commits/$sha?per_page=30"))
        check(result.getString("sha").equals(sha, ignoreCase = true)) { "GitHub returned another revision" }
        return patchFiles(result.getJSONArray("files"))
    }

    private fun patchFiles(array: JSONArray): List<GitHubPrFile> {
        return (0 until minOf(array.length(), 30)).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val path = item.getString("filename")
            if (runCatching { validateGitHubPath(path) }.isFailure) return@mapNotNull null
            val patch = if (item.isNull("patch")) null else item.optString("patch").let { raw ->
                if (raw.length > 12000) raw.take(12000) + "\n[Preview shortened]" else raw
            }
            GitHubPrFile(path, item.getString("status"), item.optInt("additions"), item.optInt("deletions"), patch)
        }
    }

    fun workflowCatalog(target: GitHubTarget): GitHubWorkflowCatalog {
        val root = JSONObject(transport.request("GET", "/repos/${target.repository}/actions/workflows?per_page=30"))
        val array = root.getJSONArray("workflows")
        val entries = (0 until minOf(array.length(), 30)).map { parseGitHubWorkflow(array.getJSONObject(it)) }
        require(entries.map { it.id }.distinct().size == entries.size) { "Duplicate workflow IDs" }
        return GitHubWorkflowCatalog(entries, root.getInt("total_count") > entries.size || array.length() > entries.size)
    }

    private fun currentWorkflow(target: GitHubTarget, id: Long): GitHubWorkflowDefinition {
        require(id > 0)
        val item = parseGitHubWorkflow(JSONObject(transport.request("GET", "/repos/${target.repository}/actions/workflows/$id")))
        require(item.id == id) { "Unexpected workflow ID" }
        return item
    }

    /** Review is entirely read-only. A changed branch or workflow requires a new review. */
    fun prepareWorkflowDispatch(target: GitHubTarget, selected: GitHubWorkflowDefinition): GitHubWorkflowDispatch {
        require(selected.state == "active") { "Workflow is not active" }
        require(currentWorkflow(target, selected.id) == selected) { "Workflow changed; refresh the catalog" }
        return GitHubWorkflowDispatch(target, selected, branchRevision(target))
    }

    fun dispatchWorkflow(review: GitHubWorkflowDispatch) {
        val target = review.target
        require(review.workflow.state == "active") { "Workflow is not active" }
        require(currentWorkflow(target, review.workflow.id) == review.workflow) { "Workflow changed; review again" }
        require(branchRevision(target) == review.headSha) { "Branch moved; review again before starting a workflow" }
        // GitHub requires a ref, not an atomic compare-and-dispatch. The branch may still move.
        transport.request("POST", "/repos/${target.repository}/actions/workflows/${review.workflow.id}/dispatches",
            JSONObject().put("ref", target.branch))
    }

    fun workflowRuns(target: GitHubTarget): List<GitHubRunInfo> {
        val array = JSONObject(transport.request("GET", "/repos/${target.repository}/actions/runs?per_page=20&branch=" + encodeGitHubComponent(target.branch))).getJSONArray("workflow_runs")
        return (0 until array.length()).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val id = item.getLong("id")
            if (id <= 0L) null else GitHubRunInfo(id, item.optString("name", "Workflow").take(100),
                item.getString("status"), if (item.isNull("conclusion")) null else item.optString("conclusion"))
        }
    }

    fun releases(target: GitHubTarget): List<GitHubReleaseInfo> {
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/releases?per_page=20"))
        return (0 until minOf(array.length(), 20)).mapNotNull { i ->
            val item = array.getJSONObject(i)
            val id = item.optLong("id")
            val tag = item.optString("tag_name")
            if (id <= 0 || item.optBoolean("draft") || tag.length !in 1..200 || tag.any { it.isISOControl() }) return@mapNotNull null
            val assets = item.optJSONArray("assets") ?: JSONArray()
            GitHubReleaseInfo(id, tag, item.optString("name", tag).take(150), item.optBoolean("prerelease"),
                (0 until minOf(assets.length(), 20)).mapNotNull { j ->
                    val asset = assets.getJSONObject(j)
                    val name = asset.optString("name").take(200)
                    val size = asset.optLong("size", -1)
                    if (name.isBlank() || size < 0) null else GitHubReleaseAsset(name, size, FileIntegrity.releaseDigest(asset.optString("digest")))
                })
        }
    }

    fun issueComments(target: GitHubTarget, number: Int): List<GitHubIssueComment> {
        require(number > 0)
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/issues/$number/comments?per_page=30"))
        return (0 until minOf(array.length(), 30)).mapNotNull { i ->
            val item = array.getJSONObject(i)
            val id = item.getLong("id")
            val body = item.opt("body") as? String ?: return@mapNotNull null
            if (id <= 0 || body.isBlank()) return@mapNotNull null
            val author = item.optJSONObject("user")?.optString("login")?.take(80).orEmpty().ifBlank { "unknown" }
            val end = if (body.length > 2000 && body[1999].isHighSurrogate()) 1999 else 2000
            GitHubIssueComment(id, author, body.take(end), body.length > end)
        }
    }

    fun openIssues(target: GitHubTarget): List<GitHubIssueInfo> {
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/issues?state=open&per_page=30"))
        return (0 until minOf(array.length(), 30)).mapNotNull { index ->
            val issue = array.getJSONObject(index)
            val number = issue.optInt("number")
            if (number <= 0 || issue.has("pull_request")) return@mapNotNull null
            GitHubIssueInfo(number, issue.optString("title").take(200),
                if (issue.isNull("body")) "" else issue.optString("body").take(3000))
        }
    }

    /** Poll the exact selected run rather than searching a changing first page. */
    fun workflowRun(target: GitHubTarget, runId: Long): GitHubRunInfo {
        require(runId > 0)
        val item = JSONObject(transport.request("GET", "/repos/${target.repository}/actions/runs/$runId"))
        require(item.getLong("id") == runId && item.optString("head_branch") == target.branch) {
            "Run no longer matches the selected branch"
        }
        return GitHubRunInfo(runId, item.optString("name", "Workflow").take(100), item.getString("status"),
            if (item.isNull("conclusion")) null else item.optString("conclusion"))
    }

    /** Read exact run identity for a cancellation review; no remote write occurs here. */
    fun prepareWorkflowCancellation(target: GitHubTarget, runId: Long): GitHubWorkflowCancellation {
        require(runId > 0)
        val item = JSONObject(transport.request("GET", "/repos/${target.repository}/actions/runs/$runId"))
        require(item.getLong("id") == runId && item.getString("head_branch") == target.branch) { "Run no longer matches the selected branch" }
        val status = item.getString("status")
        require(canCancelGitHubRun(status) && item.isNull("conclusion")) { "Workflow is no longer active; refresh Actions" }
        val attempt = item.getInt("run_attempt")
        require(attempt > 0) { "Invalid workflow attempt" }
        val name = item.getString("name")
        require(name.isNotBlank() && name.length <= 256 && name.none { it.isISOControl() }) { "Invalid workflow name" }
        return GitHubWorkflowCancellation(target, runId, attempt, checkedSha(item.getString("head_sha")), name, status)
    }

    /** Attempt may change after revalidation; the API accepts a run ID, not an atomic attempt precondition. */
    fun cancelWorkflow(reviewed: GitHubWorkflowCancellation) {
        require(canCancelGitHubRun(reviewed.status))
        val current = prepareWorkflowCancellation(reviewed.target, reviewed.runId)
        require(reviewed.matches(current)) { "Run attempt or revision changed; review again before cancelling" }
        transport.request("POST", "/repos/${reviewed.target.repository}/actions/runs/${reviewed.runId}/cancel")
    }

    fun workflowArtifacts(target: GitHubTarget, runId: Long): RunArtifacts {
        workflowRun(target, runId) // Recheck the branch before using a previously selected run.
        val root = JSONObject(transport.request("GET", "/repos/${target.repository}/actions/runs/$runId/artifacts?per_page=30"))
        val list = root.getJSONArray("artifacts")
        val seen = mutableSetOf<Long>()
        val entries = (0 until minOf(30, list.length())).map { index ->
            val item = list.getJSONObject(index)
            val id = item.getLong("id")
            val bytes = item.getLong("size_in_bytes")
            val name = item.getString("name")
            require(id > 0 && seen.add(id) && bytes >= 0 && name.isNotBlank() && name.none { it.isISOControl() })
            if (!item.isNull("workflow_run")) require(item.getJSONObject("workflow_run").getLong("id") == runId)
            RunArtifact(id, name.take(180), bytes, item.getBoolean("expired"))
        }
        return RunArtifacts(entries, root.getInt("total_count") > entries.size || list.length() > entries.size)
    }

    fun workflowJobs(target: GitHubTarget, runId: Long): List<GitHubJobInfo> {
        require(runId > 0)
        val array = JSONObject(transport.request("GET", "/repos/${target.repository}/actions/runs/$runId/jobs?per_page=30&filter=latest")).getJSONArray("jobs")
        return (0 until minOf(array.length(), 30)).mapNotNull { index ->
            val job = array.getJSONObject(index)
            val id = job.getLong("id")
            if (id <= 0) return@mapNotNull null
            val steps = job.optJSONArray("steps") ?: JSONArray()
            GitHubJobInfo(id, job.getString("name").take(150), job.getString("status"),
                if (job.isNull("conclusion")) null else job.optString("conclusion"),
                (0 until minOf(steps.length(), 20)).map { i ->
                    val step = steps.getJSONObject(i)
                    GitHubJobStep(step.getString("name").take(150), step.getString("status"),
                        if (step.isNull("conclusion")) null else step.optString("conclusion"))
                })
        }
    }

    fun jobAnnotations(target: GitHubTarget, runId: Long, jobId: Long): List<GitHubAnnotation> {
        require(runId > 0 && jobId > 0)
        val job = JSONObject(transport.request("GET", "/repos/${target.repository}/actions/jobs/$jobId"))
        check(job.getLong("id") == jobId && job.getLong("run_id") == runId) { "Job does not belong to this workflow run" }
        // Rebuild paths using the validated repository. Never fetch the server-supplied URL directly.
        val url = job.optString("check_run_url")
        val prefix = "https://api.github.com/repos/${target.repository}/check-runs/"
        check(url.startsWith(prefix, ignoreCase = true)) { "GitHub did not supply a matching check run" }
        val checkId = url.substring(prefix.length).takeIf { it.matches(Regex("[0-9]{1,19}")) }?.toLongOrNull()
        check(checkId != null && checkId > 0) { "Invalid check run ID" }
        val array = JSONArray(transport.request("GET", "/repos/${target.repository}/check-runs/$checkId/annotations?per_page=30"))
        return (0 until minOf(array.length(), 30)).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val path = item.optString("path")
            if (runCatching { validateGitHubPath(path) }.isFailure) return@mapNotNull null
            val start = item.optInt("start_line")
            val end = item.optInt("end_line")
            if (start <= 0 || end < start) return@mapNotNull null
            val level = item.optString("annotation_level")
            if (level !in setOf("notice", "warning", "failure")) return@mapNotNull null
            val message = item.opt("message") as? String ?: return@mapNotNull null
            if (message.isBlank()) return@mapNotNull null
            val limit = if (message.length > 1600 && message[1599].isHighSurrogate()) 1599 else 1600
            GitHubAnnotation(path, start, end, level, message.take(limit), message.length > limit)
        }
    }

    /** Verify the selected run is still complete and failed/cancelled before requesting a retry. */
    fun retryWorkflow(target: GitHubTarget, runId: Long, cancelled: Boolean) {
        require(runId > 0)
        val base = "/repos/${target.repository}/actions/runs/$runId"
        val run = JSONObject(transport.request("GET", base))
        check(run.getLong("id") == runId && run.optString("head_branch") == target.branch &&
            run.getString("status") == "completed") { "Workflow changed or is still running. Refresh Actions first." }
        val expected = if (cancelled) "cancelled" else "failure"
        check(run.optString("conclusion") == expected) { "Workflow result changed. Refresh Actions first." }
        transport.request("POST", base + if (cancelled) "/rerun" else "/rerun-failed-jobs", JSONObject())
    }

    /** Search a single immutable tree revision by path, without downloading file contents. */
    fun searchPaths(target: GitHubTarget, query: String): GitHubPathSearch {
        require(query.isNotBlank() && query.length <= 200) { "Enter a file name or path fragment" }
        val base = "/repos/${target.repository}/git"
        val ref = "$base/ref/heads/" + target.branch.split('/').joinToString("/") { encodeGitHubComponent(it) }
        val commit = checkedSha(JSONObject(transport.request("GET", ref)).getJSONObject("object").getString("sha"))
        val tree = checkedSha(JSONObject(transport.request("GET", "$base/commits/$commit")).getJSONObject("tree").getString("sha"))
        val res = JSONObject(transport.request("GET", "$base/trees/$tree?recursive=1"))
        val entries = res.getJSONArray("tree")
        val paths = mutableListOf<String>()
        var limited = res.optBoolean("truncated")
        for (i in 0 until entries.length()) {
            val entry = entries.getJSONObject(i)
            if (entry.optString("type") != "blob" || entry.optString("mode") !in listOf("100644", "100755") ||
                entry.optLong("size", Long.MAX_VALUE) !in 0..GITHUB_FILE_LIMIT.toLong()) continue
            val path = entry.getString("path")
            if (!path.contains(query.trim(), ignoreCase = true)) continue
            if (runCatching { validateGitHubPath(path) }.isFailure) continue
            if (paths.size == 100) { limited = true; break }
            paths.add(path)
        }
        return GitHubPathSearch(paths.sorted(), limited)
    }

    fun list(target: GitHubTarget, directory: String): List<GitHubEntry> {
        val array = JSONArray(transport.request("GET", target.contentsPath(directory, true)))
        return (0 until array.length()).mapNotNull { index ->
            val entry = array.getJSONObject(index)
            val type = entry.optString("type")
            val path = entry.getString("path")
            // Do not browse into submodules or follow symlinks.
            if (type !in listOf("dir", "file")) return@mapNotNull null
            validateGitHubPath(path)
            GitHubEntry(entry.getString("name"), path, type == "dir")
        }.sortedWith(compareByDescending<GitHubEntry> { it.directory }.thenBy { it.name.lowercase(java.util.Locale.ROOT) })
    }

    fun pull(target: GitHubTarget, path: String): GitHubFile {
        validateGitHubPath(path)
        val json = JSONObject(transport.request("GET", target.contentsPath(path, true)))
        require(json.optString("type") == "file" && json.optString("encoding") == "base64" &&
            json.optString("path") == path && !json.has("target") && !json.has("submodule_git_url")) { "Only regular text files can be pulled" }
        val size = json.getLong("size")
        require(size in 0..GITHUB_FILE_LIMIT.toLong()) { "Text file exceeds the 256 KiB editor limit" }
        val bytes = Base64.getDecoder().decode(json.getString("content").replace("\n", "").replace("\r", ""))
        require(bytes.size.toLong() == size) { "Incomplete file response" }
        val content = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        validateGitHubText(content)
        val sha = checkedSha(json.getString("sha"))
        return GitHubFile(target, path, sha, content)
    }

    /** A null SHA explicitly creates a new file; a pulled SHA protects existing files from stale edits. */
    fun push(file: GitHubFile, newText: String, message: String): GitHubCommit {
        validateGitHubPath(file.path)
        require(message.isNotBlank() && message.length <= 250) { "Enter a commit message (up to 250 characters)" }
        require(file.sha == null || newText != file.text) { "No changes to commit" }
        val payload = JSONObject()
            .put("message", message.trim())
            .put("content", Base64.getEncoder().encodeToString(validateGitHubText(newText)))
            .put("branch", file.target.branch)
        file.sha?.let { payload.put("sha", checkedSha(it)) }
        val result = JSONObject(transport.request("PUT", file.target.contentsPath(file.path, false), payload))
        val nextSha = checkedSha(result.getJSONObject("content").getString("sha"))
        val commitSha = checkedSha(result.getJSONObject("commit").getString("sha"))
        return GitHubCommit(commitSha, file.copy(sha = nextSha, text = newText))
    }

    private fun checkedSha(sha: String): String {
        require(sha.matches(Regex("[0-9a-fA-F]{40}"))) { "Invalid GitHub file revision" }
        return sha
    }
}

/** Accept one complete fenced code block only. Do not guess which block is a replacement. */
internal fun githubReplacementFromReply(reply: String): String? {
    val lines = reply.replace("\r\n", "\n").split('\n')
    var opened = false
    var completed = false
    val content = mutableListOf<String>()
    for (line in lines) {
        if (line.trimStart().startsWith("```")) {
            // Reject nested, multiple or malformed fences.
            if (!line.startsWith("```") || line.startsWith("````")) return null
            if (!opened && !completed) {
                if (!line.removePrefix("```").matches(Regex("[A-Za-z0-9_+.#-]*"))) return null
                opened = true
            } else if (opened && line.trim() == "```") {
                opened = false
                completed = true
            } else return null
        } else if (opened) content.add(line)
    }
    if (opened || !completed || content.isEmpty()) return null
    val replacement = content.joinToString("\n") + "\n"
    return runCatching { validateGitHubText(replacement); replacement }.getOrNull()
}
