package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class GitHubMultiReviewTest {
    private val target = GitHubTarget("owner/repo", "main")
    private val sha = "a".repeat(40)
    private val pr = GitHubPrDetails(7, "Review", "", "open", false, "main", "feature", sha, true, 5)
    private fun file(path: String, patch: String?) = GitHubPrFile(path, "modified", 1, 1, patch)

    @Test fun selectedPatchesOnlyAndBounded() {
        val draft = multiFilePrReviewDraft(target, pr,
            listOf(file("a.kt", "a".repeat(4000) + "omitted"), file("b.kt", "second"), file("private.kt", "private secret")),
            setOf("a.kt", "b.kt"))
        assertTrue(draft.contains(sha))
        assertTrue(draft.contains("second"))
        assertTrue(draft.contains("shortened"))
        assertFalse(draft.contains("omitted"))
        assertFalse(draft.contains("private secret"))
        assertFalse(draft.contains("private.kt"))
    }

    @Test fun requiresUniqueTextPatchesAndMatchingTarget() {
        assertTrue(runCatching { multiFilePrReviewDraft(target, pr, listOf(file("a.kt", null)), setOf("a.kt")) }.isFailure)
        assertTrue(runCatching { multiFilePrReviewDraft(target, pr, listOf(file("a.kt", "x"), file("a.kt", "y")), setOf("a.kt")) }.isFailure)
        assertTrue(runCatching { multiFilePrReviewDraft(target.copy(branch = "other"), pr, listOf(file("a.kt", "x")), setOf("a.kt")) }.isFailure)
        assertTrue(runCatching { multiFilePrReviewDraft(target, pr, emptyList(), setOf("a", "b", "c", "d")) }.isFailure)
    }

    @Test fun checkDraftIncludesPendingAndFailedWithoutSuccessOrWrongRevision() {
        val checks = GitHubCommitChecks(sha, 4, listOf(
            GitHubCommitCheck(1, "failed build", "completed", "failure"),
            GitHubCommitCheck(2, "pending test", "queued", null),
            GitHubCommitCheck(3, "passing build", "completed", "success")))
        val draft = prCheckDiagnosisDraft(target, pr, checks)
        assertTrue(draft.contains("failed build"))
        assertTrue(draft.contains("pending test"))
        assertFalse(draft.contains("passing build"))
        assertTrue(runCatching { prCheckDiagnosisDraft(target, pr, checks.copy(sha = "b".repeat(40))) }.isFailure)
    }
}
