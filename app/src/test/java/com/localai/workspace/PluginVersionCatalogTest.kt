package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class PluginVersionCatalogTest {
    private fun manifest(id: String = "example.plugin", version: String = "1.0.0", permissions: String = "[]") =
        """{"schemaVersion":1,"id":"$id","displayName":"Example","version":"$version","permissions":$permissions}"""

    private fun applyChanges(values: Map<String, String>, changes: Map<String, String?>): Map<String, String> =
        values.toMutableMap().apply { changes.forEach { (key, value) -> if (value == null) remove(key) else put(key, value) } }

    @Test fun migratesLegacyManifestAndSwapsExactPreviousCopy() {
        val id = "example.plugin"
        val first = mapOf(id to manifest())
        val second = manifest(version = "2.0.0", permissions = """["NETWORK"]""")
        val updated = applyChanges(first, PluginVersionCatalog.replace(PluginVersionCatalog.read(first), id, second))
        val reviewed = PluginVersionCatalog.read(updated).single()
        assertEquals("2.0.0", reviewed.active.version)
        assertEquals("1.0.0", reviewed.previous?.version)
        assertTrue(PluginVersionCatalog.replace(listOf(reviewed), id, second).isEmpty())
        val restored = applyChanges(updated, PluginVersionCatalog.swap(listOf(reviewed), reviewed))
        val record = PluginVersionCatalog.read(restored).single()
        assertEquals("1.0.0", record.active.version)
        assertEquals("2.0.0", record.previous?.version)
        assertFalse(PluginGrant(emptySet()).permits(requireNotNull(record.previous).descriptor))
        assertTrue(applyChanges(restored, PluginVersionCatalog.replace(listOf(record), id, null)).isEmpty())
    }

    @Test fun rejectsWrongIdOrStaleReview() {
        val id = "example.plugin"
        val first = StoredPluginVersion(manifest(), null)
        val reviewed = StoredPluginVersion(manifest(version = "2.0.0"), first.activeRaw)
        val changed = StoredPluginVersion(manifest(version = "3.0.0"), reviewed.activeRaw)
        assertTrue(runCatching { PluginVersionCatalog.swap(listOf(changed), reviewed) }.isFailure)
        assertTrue(runCatching { PluginVersionCatalog.replace(listOf(first), id, manifest(id = "other")) }.isFailure)
        assertTrue(runCatching { PluginVersionCatalog.read(mapOf("previous:$id" to manifest())) }.isFailure)
        assertTrue(runCatching { StoredPluginVersion(manifest(), manifest(id = "other")) }.isFailure)
    }

    @Test fun historyDoesNotCountAgainstActiveLimit() {
        val values = (0 until 32).associate { i -> "plugin.$i" to manifest(id = "plugin.$i") }
        val records = PluginVersionCatalog.read(values)
        assertTrue(runCatching { PluginVersionCatalog.replace(records, "new", manifest(id = "new")) }.isFailure)
        val updated = applyChanges(values, PluginVersionCatalog.replace(records, "plugin.0", manifest(id = "plugin.0", version = "2.0.0")))
        assertEquals(33, updated.size)
        assertEquals(32, PluginVersionCatalog.read(updated).size)
    }
}
