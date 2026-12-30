package com.localai.workspace

internal data class GitHubTextEdit(val updated: String, val matches: Int, val lines: List<Int>)

/** Literal, case-sensitive, non-overlapping matches. Bound growth before building the result. */
internal fun previewGitHubEdit(source: String, find: String, replacement: String, all: Boolean): GitHubTextEdit {
    require(find.isNotEmpty()) { "Enter text to find" }
    val originalBytes = validateGitHubText(source).size
    val delta = validateGitHubText(replacement).size - validateGitHubText(find).size
    var start = 0
    var matches = 0
    var line = 1
    val lines = mutableListOf<Int>()
    while (start < source.length) {
        val index = source.indexOf(find, start)
        if (index < 0) break
        matches++
        if (lines.size < 12) {
            for (i in start until index) if (source[i] == '\n') line++
            if (lines.lastOrNull() != line) lines.add(line)
            for (i in index until index + find.length) if (source[i] == '\n') line++
        }
        if (!all) break
        start = index + find.length
    }
    require(matches > 0) { "No exact matches in this file" }
    require(originalBytes + matches.toLong() * delta <= GITHUB_FILE_LIMIT) { "Result exceeds the 256 KiB file limit" }
    val updated = if (all) source.replace(find, replacement) else source.replaceFirst(find, replacement)
    validateGitHubText(updated)
    return GitHubTextEdit(updated, matches, lines)
}
