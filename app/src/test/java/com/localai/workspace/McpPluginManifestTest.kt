package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class McpPluginManifestTest {
    private fun manifest(endpoint: Any = "https://example.invalid/mcp", permissions: List<String> = listOf("NETWORK")) =
        JSONObject().put("schemaVersion", 1).put("id", "example.mcp").put("displayName", "Example")
            .put("version", "1.0.0").put("permissions", JSONArray(permissions)).put("mcpEndpoint", endpoint)

    @Test fun acceptsMetadataOnlyWithoutGrantingAccess() {
        val plugin = PluginManifest.parse(manifest().toString())
        assertEquals("https://example.invalid/mcp", plugin.mcpEndpoint)
        assertNull(plugin.offlineRecipe)
        assertFalse(PluginGrant(emptySet()).permits(plugin.descriptor))
    }

    @Test fun rejectsCredentialsAndUnsafeAddresses() {
        for (address in listOf("http://example.invalid/mcp", "https://user:pass@example.invalid/mcp",
            "https://example.invalid/mcp?token=secret", "https://example.invalid/mcp#fragment",
            "https://example.invalid:99999/mcp", "https://example.invalid/mcp\n", "https:///mcp")) {
            assertTrue(address, runCatching { PluginManifest.parse(manifest(address).toString()) }.isFailure)
        }
        assertTrue(runCatching { PluginManifest.parse(manifest(123).toString()) }.isFailure)
    }

    @Test fun rejectsExtraPermissionsExecutionFieldsAndCredentials() {
        for (raw in listOf(manifest(permissions = emptyList()), manifest(permissions = listOf("NETWORK", "WRITE_REPOSITORY")),
            manifest().put("token", "not allowed"), manifest().put("script", "not allowed"),
            manifest().put("offlineRecipe", JSONObject()))) {
            assertTrue(runCatching { PluginManifest.parse(raw.toString()) }.isFailure)
        }
    }
}
