package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class TaskTransitionTest {
    private val queued = TaskCheckpoint("task1", WorkspaceReview.AI_TITLE, TaskPhase.QUEUED, 0)
    private val running = queued.copy(phase = TaskPhase.RUNNING, reviewFingerprint = "a".repeat(64))
    private val first = running.copy(completedSteps = 1, reviewNotes = listOf("first"))

    @Test fun allowsProgressPauseResumeAndCancellation() {
        queued.validateSuccessor(running)
        running.validateSuccessor(first)
        val paused = first.copy(phase = TaskPhase.PAUSED)
        first.validateSuccessor(paused)
        paused.validateSuccessor(first)
        first.validateSuccessor(first.copy(phase = TaskPhase.CANCELLED))
        assertEquals(TaskPhase.INTERRUPTED, first.recovered().phase)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsProgressRollback() { first.validateSuccessor(running) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsChangedInputFingerprint() {
        first.validateSuccessor(first.copy(reviewFingerprint = "b".repeat(64)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRewritingCompletedFinding() {
        first.validateSuccessor(first.copy(reviewNotes = listOf("rewritten")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesPrematureCompletion() { first.validateSuccessor(first.copy(phase = TaskPhase.COMPLETED)) }

    @Test(expected = IllegalArgumentException::class)
    fun cancelledTasksCannotRestartUnderOldIdentity() {
        first.copy(phase = TaskPhase.CANCELLED).validateSuccessor(first)
    }

    @Test fun completeReviewRequiresAllFourReports() {
        val finished = running.copy(completedSteps = 4, reviewNotes = listOf("one", "two", "three", "four"))
        first.validateSuccessor(finished.copy(reviewNotes = listOf("first", "two", "three", "four")))
        finished.validateSuccessor(finished.copy(phase = TaskPhase.COMPLETED))
    }
}
