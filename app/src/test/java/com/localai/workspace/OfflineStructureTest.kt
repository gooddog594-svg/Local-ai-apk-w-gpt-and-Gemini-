package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class OfflineStructureTest {
    @Test fun reportsNestedTypesWithoutEchoingValues() {
        val result = OfflineTools.run(OfflineTool.JSON_STRUCTURE, """{"private":[{"x":true},18,null,"secret"]}""")
        assertTrue(result.contains("Maximum depth from root: 3"))
        for (entry in listOf("Objects: 2", "Arrays: 1", "Strings: 1", "Numbers: 1", "Booleans: 1", "Nulls: 1")) {
            assertTrue(result.contains(entry))
        }
        assertFalse(result.contains("private"))
        assertFalse(result.contains("secret"))
    }
    @Test fun countsUniquePathsDepthAndExtensions() {
        val result = OfflineTools.run(OfflineTool.PATH_INVENTORY, "src/A.kt\nsrc/B.KT\nsrc/A.kt\n.gitignore\ndocs/more/README.md")
        for (entry in listOf("Unique paths: 4", "Duplicate lines: 1", "Maximum directory depth: 2",
            "kt: 2", "md: 1", "(no extension): 1")) assertTrue(result.contains(entry))
        assertFalse(result.contains("src/A.kt"))
    }
    @Test fun rejectsInvalidPathsAndExcessiveNesting() {
        for (path in listOf("../file", "/absolute", "C:/file", "a//b")) {
            assertThrows(IllegalArgumentException::class.java) { OfflineTools.run(OfflineTool.PATH_INVENTORY, path) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineTools.run(OfflineTool.JSON_STRUCTURE, "[".repeat(33) + "]".repeat(33))
        }
    }
    @Test fun everyCategoryHasAStableRecipeOperation() {
        for (category in OfflineToolCategory.entries) assertTrue(OfflineTool.entries.any { it.category == category })
        val recipe = OfflineToolRecipe("Inventory", listOf(OfflineTool.PATH_INVENTORY))
        assertEquals(recipe, OfflineToolRecipe.parse(recipe.toJson()))
    }
}
