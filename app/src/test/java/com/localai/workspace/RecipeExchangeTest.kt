package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class RecipeExchangeTest {
    @Test fun exportRoundTripPreservesQuotedNameAndSteps() {
        val recipe = OfflineToolRecipe("Review [\"A\"] / #1", listOf(OfflineTool.ANDROID_CRASH, OfflineTool.TEXT_STATS))
        assertEquals(recipe, OfflineToolRecipe.read(("\uFEFF" + recipe.toJson()).byteInputStream()))
    }

    @Test fun rejectsInvalidFilesBeforeRunning() {
        val raw = OfflineToolRecipe("Demo", listOf(OfflineTool.TEXT_STATS)).toJson()
        for (value in listOf(raw + "{}", raw + " ".repeat(4096), "[".repeat(2000), raw.replace("TEXT_STATS", "UNKNOWN"))) {
            assertThrows(IllegalArgumentException::class.java) { OfflineToolRecipe.read(value.byteInputStream()) }
        }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            OfflineToolRecipe.read(byteArrayOf(0xc0.toByte()).inputStream())
        }
    }

    @Test fun crashSummaryOmitsMessagesAndBoundsFrames() {
        val log = "E AndroidRuntime: java.lang.IllegalStateException: private message\n" +
            "E AndroidRuntime:   at demo.Main.run(Main.kt:14)\n".repeat(5) +
            "Caused by: java.io.IOException: secret\n at demo.File.read(File.java:22)"
        val result = OfflineTools.run(OfflineTool.ANDROID_CRASH, log)
        assertTrue(result.contains("java.io.IOException"))
        assertTrue(result.contains("File.java:22"))
        assertEquals(3, result.lines().count { it.contains("Main.kt") })
        assertFalse(result.contains("private") || result.contains("secret"))
        assertThrows(IllegalArgumentException::class.java) { AndroidCrashSummary.fromLog("normal log") }
    }
}
