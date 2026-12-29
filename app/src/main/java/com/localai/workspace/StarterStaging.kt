package com.localai.workspace

internal fun validStarterFolder(folder: String) = folder.matches(Regex("[A-Za-z0-9_-]{1,80}"))

internal fun stageStarterFiles(snapshot: GitHubWorkspaceSnapshot, target: GitHubTarget,
    folder: String, files: List<StarterFile>): GitHubWorkspaceSnapshot {
    require(validStarterFolder(folder))
    require(files.map { it.path } == listOf("index.html", "styles.css", "app.js", "README.md"))
    val staged = files.fold(snapshot.staged) { previous, file ->
        val path = "$folder/${file.path}"
        require(previous.none {
            val other = it.original.path
            other == path || other.startsWith("$path/") || path.startsWith("$other/")
        })
        require(file.content.isNotBlank() && validateGitHubText(file.content).size <= 32768)
        stageGitHubFile(previous, GitHubStagedFile(GitHubFile(target, path, null, ""), file.content))
    }
    return snapshot.copy(staged = staged)
}
