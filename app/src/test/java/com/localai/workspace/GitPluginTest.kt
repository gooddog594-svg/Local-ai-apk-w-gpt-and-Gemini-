package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class GitPluginTest {
    @Test fun onlyCountsChangesInHunks() {
        val patch = "--- a\n+++ b\n@@ -1,2 +1,2 @@ fun\n context\n---old\n+++new\n--- c\n+++ d\n@@ -0,0 +1 @@\n+secret"
        assertEquals("Git patch excerpt\nHunks: 2\nAdded lines: 2\nRemoved lines: 1",
            OfflineTools.run(OfflineTool.PATCH_STATS, patch))
        assertThrows(IllegalArgumentException::class.java) { OfflineTools.run(OfflineTool.PATCH_STATS, "+not a patch") }
    }

    @Test fun summarizesAnnotationsWithoutEchoingContent() {
        val log = "2026-01-01T01:02:03Z ##[error]private\r\n::notice::hello\n::warning file=a::detail\nignored error"
        assertEquals("Annotation lines in excerpt\nErrors: 1\nWarnings: 1\nNotices: 1",
            OfflineTools.run(OfflineTool.ACTIONS_LOG, log))
    }

    @Test fun resourcePressureAndCompetingTasksBlockStarts() {
        assertNull(PluginWorkPolicy.pause(null, false))
        assertNotNull(PluginWorkPolicy.pause(null, true))
        assertEquals("low RAM", PluginWorkPolicy.pause("low RAM", true))
    }
}
