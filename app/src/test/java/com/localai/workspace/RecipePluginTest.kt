package com.localai.workspace

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RecipePluginTest {
    private fun manifest(permissions: String = "[]", steps: String = """["UNIQUE_LINES","TEXT_STATS"]""") =
        """{"schemaVersion":1,"id":"local.stats","displayName":"Clean text","version":"1.0.0",
        "permissions":$permissions,"offlineRecipe":{"schemaVersion":1,"name":"Clean","steps":$steps}}"""

    @Test fun packageRunsOnlyExplicitBuiltInSteps() {
        val parsed = PluginManifest.parse(manifest())
        assertTrue(parsed.descriptor.permissions.isEmpty())
        val recipe = checkNotNull(parsed.offlineRecipe)
        assertEquals(listOf(OfflineTool.UNIQUE_LINES, OfflineTool.TEXT_STATS), recipe.steps)
        assertTrue(recipe.run("b\na\nb").contains("Lines: 2"))
        assertEquals(recipe, OfflineToolRecipe.parse(recipe.toJson()))
    }

    @Test fun rejectsPermissionRequestsAndUnknownOperations() {
        for (input in listOf(manifest("""["NETWORK"]"""), manifest("""["READ_REPOSITORY"]"""),
            manifest(steps = """["SHELL"]"""), manifest(steps = "[]"))) {
            assertThrows(IllegalArgumentException::class.java) { PluginManifest.parse(input) }
        }
    }

    @Test fun rejectsAdditionalExecutableFieldsAndTrailingContent() {
        val raw = JSONObject(manifest()).put("script", "echo hello").toString()
        assertThrows(IllegalArgumentException::class.java) { PluginManifest.parse(raw) }
        assertThrows(IllegalArgumentException::class.java) { PluginManifest.parse(manifest() + "{}") }
    }

    @Test fun legacyMetadataStillDoesNotRun() {
        val legacy = JSONObject(manifest()).apply { remove("offlineRecipe") }
        assertNull(PluginManifest.parse(legacy.toString()).offlineRecipe)
    }
}
