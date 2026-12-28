package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class PluginManifestTest {
    private fun manifest(permissions: String = """["NETWORK"]""", version: Int = 1) =
        """{"schemaVersion":$version,"id":"example.reader","displayName":"Reader","version":"1.0.0","permissions":$permissions}"""

    @Test fun validManifestDoesNotGrantAccess() {
        val parsed = PluginManifest.parse(manifest())
        assertEquals("example.reader", parsed.descriptor.id)
        assertFalse(PluginGrant(emptySet()).permits(parsed.descriptor))
        assertTrue(PluginGrant(setOf(PluginPermission.NETWORK)).permits(parsed.descriptor))
    }

    @Test fun rejectsUnsupportedSchemaAndPermissions() {
        assertTrue(runCatching { PluginManifest.parse(manifest(version = 2)) }.isFailure)
        assertTrue(runCatching { PluginManifest.parse(manifest("""["UNKNOWN"]""")) }.isFailure)
        assertTrue(runCatching { PluginManifest.parse(manifest("""["NETWORK","NETWORK"]""")) }.isFailure)
    }

    @Test fun rejectsOversizedManifest() {
        assertTrue(runCatching { PluginManifest.parse(manifest() + " ".repeat(16384)) }.isFailure)
    }
}
