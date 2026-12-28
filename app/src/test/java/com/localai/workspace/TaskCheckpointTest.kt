package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class TaskCheckpointTest {
    @Test fun interruptedWorkRequiresExplicitRecovery() {
        val running = TaskCheckpoint("task-1", "Build project", TaskPhase.RUNNING, 3)
        assertEquals(running.copy(phase = TaskPhase.INTERRUPTED), running.recovered())
    }

    @Test fun otherPhasesRemainUnchanged() {
        TaskPhase.entries.filter { it != TaskPhase.RUNNING }.forEach { phase ->
            val task = TaskCheckpoint("task-1", "Build project", phase, 2)
            assertEquals(task, task.recovered())
        }
    }

    @Test fun invalidCheckpointsAreRejected() {
        assertTrue(runCatching { TaskCheckpoint("../task", "Build", TaskPhase.QUEUED, 0) }.isFailure)
        assertTrue(runCatching { TaskCheckpoint("task", "", TaskPhase.QUEUED, 0) }.isFailure)
        assertTrue(runCatching { TaskCheckpoint("task", "Build", TaskPhase.QUEUED, -1) }.isFailure)
    }
}
