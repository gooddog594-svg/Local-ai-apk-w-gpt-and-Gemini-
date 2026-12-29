package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class WorkspaceReviewTest {
    private val target = GitHubTarget("owner/repo", "main")

    @Test fun usesGitBlobHashRatherThanPlainTextHash() {
        assertEquals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391", WorkspaceReview.gitBlobHash(""))
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", WorkspaceReview.gitBlobHash("hello\n"))
    }

    @Test fun fingerprintChangesWhenStagedReplacementChanges() {
        val original = GitHubFile(target, "hello.txt", WorkspaceReview.gitBlobHash("hello\n"), "hello\n")
        val first = GitHubWorkspaceSnapshot(staged = listOf(GitHubStagedFile(original, "world\n")))
        val second = first.copy(staged = listOf(GitHubStagedFile(original, "different\n")))
        assertEquals(WorkspaceReview.fingerprint(first), WorkspaceReview.fingerprint(first))
        assertNotEquals(WorkspaceReview.fingerprint(first), WorkspaceReview.fingerprint(second))
        assertTrue(WorkspaceReview.step(first, 1).contains("0 cached original hash mismatches"))
    }

    @Test fun emptyWorkspaceReportsActualZeroCounts() {
        val empty = GitHubWorkspaceSnapshot()
        assertTrue(WorkspaceReview.step(empty, 0).contains("0 cached files"))
        assertTrue(WorkspaceReview.step(empty, 3).contains("0 replacement bytes"))
    }

    @Test fun recoveryPreservesReviewNotesAndFingerprint() {
        val first = TaskCheckpoint("review1", WorkspaceReview.TITLE, TaskPhase.RUNNING, 1,
            "a".repeat(64), listOf("First check"))
        val recovered = first.recovered()
        assertEquals(TaskPhase.INTERRUPTED, recovered.phase)
        assertEquals(first.reviewNotes, recovered.reviewNotes)
        assertEquals(first.reviewFingerprint, recovered.reviewFingerprint)
        assertEquals(1, recovered.completedSteps)
    }

    @Test fun aiReviewUsesSmallUntrustedSourceContextAndBoundedResults() {
        val original = GitHubFile(target, "hello.txt", WorkspaceReview.gitBlobHash("old"), "old")
        val snapshot = GitHubWorkspaceSnapshot(staged = listOf(GitHubStagedFile(original, "new code " + "x".repeat(3000))))
        val prompt = WorkspaceReview.aiPrompt(snapshot, 1)
        assertTrue(prompt.contains("likely bugs"))
        assertTrue(prompt.contains("new code"))
        assertTrue(prompt.contains("untrusted source"))
        assertTrue(prompt.length < 2000)
        assertTrue(WorkspaceReview.aiNote("x".repeat(1000)).length <= 500)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aiReviewRequiresSelectedContext() {
        WorkspaceReview.aiPrompt(GitHubWorkspaceSnapshot(), 0)
    }

    @Test fun modelIdentityParticipatesInReviewFingerprint() {
        val file = java.io.File.createTempFile("test-model", ".gguf")
        try {
            file.writeText("first")
            val first = WorkspaceReview.aiFingerprint(GitHubWorkspaceSnapshot(), file)
            file.appendText("new content")
            assertNotEquals(first, WorkspaceReview.aiFingerprint(GitHubWorkspaceSnapshot(), file))
        } finally { file.delete() }
    }
}
