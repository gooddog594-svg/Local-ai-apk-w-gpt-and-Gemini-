package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class StarterStagingTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val files = StarterProject.create("Example", StarterKind.NOTES)
    @Test fun fourFilesRoundTripWithExistingContext() {
        val initial = GitHubWorkspaceSnapshot(context = listOf(GitHubFile(target, "notes.txt", null, "context")))
        val next = stageStarterFiles(initial, target, "app", files)
        assertEquals(initial.context, next.context)
        assertEquals(files.map { "app/" + it.path }, next.staged.map { it.original.path })
        assertTrue(next.staged.all { it.original.sha == null })
        assertEquals(next, GitHubWorkspaceCodec.decode(GitHubWorkspaceCodec.encode(next)))
    }
    @Test fun rejectsConflictsWithoutMutatingOriginal() {
        val next = stageStarterFiles(GitHubWorkspaceSnapshot(), target, "app", files)
        for (folder in listOf("app", ".github", "../app", "")) {
            assertThrows(IllegalArgumentException::class.java) { stageStarterFiles(next, target, folder, files) }
        }
        assertThrows(IllegalArgumentException::class.java) { stageStarterFiles(next, target.copy(branch = "dev"), "other", files) }
        val full = stageStarterFiles(next, target, "second", files)
        assertThrows(IllegalArgumentException::class.java) { stageStarterFiles(full, target, "third", files) }
        assertEquals(4, next.staged.size)
    }
}
