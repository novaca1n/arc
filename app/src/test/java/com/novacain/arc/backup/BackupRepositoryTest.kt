package com.novacain.arc.backup

import com.novacain.arc.update.UpdateStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRepositoryTest {

    private class FakeUpdateStore(
        override var autoCheckEnabled: Boolean = true,
        override var lastCheckMs: Long = 0L,
        override var cachedReleaseJson: String? = null,
        override var dismissedTag: String? = null,
    ) : UpdateStore

    private class FakeBackupPluginStorage(
        initialPlugins: List<BackupPluginInfo> = emptyList(),
        initialPrefs: Map<String, String> = emptyMap(),
    ) : BackupPluginStorage {
        val plugins = initialPlugins.associateBy { it.pluginId }.toMutableMap()
        val prefsByPlugin = initialPrefs.toMutableMap()
        val setEnabledCalls = mutableListOf<Pair<String, Boolean>>()
        val savePrefsCalls = mutableListOf<String>()

        override fun listInstalled(): List<BackupPluginInfo> = plugins.values.toList()

        override fun setEnabled(pluginId: String, enabled: Boolean) {
            setEnabledCalls.add(pluginId to enabled)
            val existing = plugins[pluginId] ?: return
            plugins[pluginId] = existing.copy(enabled = enabled)
        }

        override fun getPrefsJson(pluginId: String): String = prefsByPlugin[pluginId] ?: "{}"

        override fun savePrefsJson(pluginId: String, json: String) {
            savePrefsCalls.add(pluginId)
            prefsByPlugin[pluginId] = json
        }
    }

    @Test
    fun createSnapshotExportsAutoCheckAndInstalledPluginsAndExcludesInternalState() {
        val updateStore = FakeUpdateStore(
            autoCheckEnabled = false,
            lastCheckMs = 999_999_999L,
            cachedReleaseJson = """[{"tag_name":"v9.9.9"}]""",
            dismissedTag = "v9.9.8",
        )
        val rawPrefs = JSONObject().apply {
            put("bool_key", true)
            put("int_key", 12)
            put("long_key", 5_000_000_000L)
            put("float_key", 1.5)
            put("string_key", "value")
            put("set_key", JSONArray(listOf("x", "y")))
        }.toString()

        val pluginStorage = FakeBackupPluginStorage(
            initialPlugins = listOf(
                BackupPluginInfo(pluginId = "com.example.clock", name = "Clock", enabled = true),
                BackupPluginInfo(pluginId = "com.example.pill", name = "Pill", enabled = false),
            ),
            initialPrefs = mapOf(
                "com.example.clock" to rawPrefs,
            ),
        )

        val repo = BackupRepository(pluginStorage, updateStore)
        val snapshot = repo.createSnapshot(
            appVersion = "0.1.0-alpha5",
            exportedAt = "2026-12-15T14:00:00Z",
        )

        assertEquals(BackupDocument.CURRENT_SCHEMA_VERSION, snapshot.schemaVersion)
        assertEquals("0.1.0-alpha5", snapshot.appVersion)
        assertEquals("2026-12-15T14:00:00Z", snapshot.exportedAt)
        assertEquals(AppSettingsBackup(autoCheckEnabled = false), snapshot.appSettings)
        assertEquals(setOf("com.example.clock", "com.example.pill"), snapshot.plugins.keys)

        val clock = snapshot.plugins.getValue("com.example.clock")
        assertTrue(clock.enabled)
        assertEquals(TypedPrefValue.BoolVal(true), clock.prefs["bool_key"])
        assertEquals(TypedPrefValue.IntVal(12), clock.prefs["int_key"])
        assertEquals(TypedPrefValue.LongVal(5_000_000_000L), clock.prefs["long_key"])
        assertEquals(TypedPrefValue.FloatVal(1.5f), clock.prefs["float_key"])
        assertEquals(TypedPrefValue.StringVal("value"), clock.prefs["string_key"])
        assertEquals(TypedPrefValue.StringSetVal(setOf("x", "y")), clock.prefs["set_key"])

        val pill = snapshot.plugins.getValue("com.example.pill")
        assertFalse(pill.enabled)
        assertTrue(pill.prefs.isEmpty())

        val serialized = JsonBackupCodec().serialize(snapshot)
        assertFalse(serialized.contains("lastCheckMs"))
        assertFalse(serialized.contains("cachedReleaseJson"))
        assertFalse(serialized.contains("dismissedTag"))
        assertFalse(serialized.contains("v9.9.9"))
        assertFalse(serialized.contains("v9.9.8"))
        assertFalse(serialized.contains("999999999"))
        assertFalse(serialized.contains("guard", ignoreCase = true))
        assertFalse(serialized.contains("apk", ignoreCase = true))
    }

    @Test
    fun previewImportSplitsMatchedAndSkippedPlugins() {
        val updateStore = FakeUpdateStore()
        val pluginStorage = FakeBackupPluginStorage(
            initialPlugins = listOf(
                BackupPluginInfo(pluginId = "com.example.clock", name = "Clock Tweaks", enabled = false),
                BackupPluginInfo(pluginId = "com.example.other", name = "Other", enabled = true),
            ),
        )
        val document = BackupDocument(
            exportedAt = "2026-12-15T14:00:00Z",
            appVersion = "0.1.0-alpha5",
            appSettings = AppSettingsBackup(autoCheckEnabled = true),
            plugins = linkedMapOf(
                "com.example.clock" to PluginBackupEntry(enabled = true, prefs = emptyMap()),
                "com.example.missing" to PluginBackupEntry(enabled = true, prefs = emptyMap()),
            ),
        )

        val repo = BackupRepository(pluginStorage, updateStore)
        val preview = repo.previewImport(document)

        assertEquals("2026-12-15T14:00:00Z", preview.exportedAt)
        assertEquals("0.1.0-alpha5", preview.appVersion)
        assertEquals(listOf(PluginSummary("com.example.clock", "Clock Tweaks")), preview.matchedPlugins)
        assertEquals(listOf("com.example.missing"), preview.skippedPlugins)
        assertEquals(document, preview.document)
    }

    @Test
    fun applyImportUpdatesAutoCheckAndRestoresOnlyInstalledPlugins() {
        val updateStore = FakeUpdateStore(
            autoCheckEnabled = true,
            lastCheckMs = 42L,
            cachedReleaseJson = "cached",
            dismissedTag = "v0.1.0",
        )
        val pluginStorage = FakeBackupPluginStorage(
            initialPlugins = listOf(
                BackupPluginInfo(pluginId = "com.example.clock", name = "Clock", enabled = false),
            ),
        )
        val document = BackupDocument(
            exportedAt = "2026-12-15T14:00:00Z",
            appVersion = "0.1.0-alpha5",
            appSettings = AppSettingsBackup(autoCheckEnabled = false),
            plugins = linkedMapOf(
                "com.example.clock" to PluginBackupEntry(
                    enabled = true,
                    prefs = mapOf(
                        "enabled_feature" to TypedPrefValue.BoolVal(true),
                        "count" to TypedPrefValue.IntVal(7),
                        "big_num" to TypedPrefValue.LongVal(9_000_000_000L),
                        "scale" to TypedPrefValue.FloatVal(2.5f),
                        "label" to TypedPrefValue.StringVal("custom"),
                        "tags" to TypedPrefValue.StringSetVal(setOf("one", "two")),
                    ),
                ),
                "com.example.uninstalled" to PluginBackupEntry(
                    enabled = true,
                    prefs = mapOf("secret" to TypedPrefValue.StringVal("should_not_exist")),
                ),
            ),
        )

        val repo = BackupRepository(pluginStorage, updateStore)
        val result = repo.applyImport(document)

        assertEquals(BackupRestoreResult(restoredPluginCount = 1, skippedPluginCount = 1), result)
        assertFalse(updateStore.autoCheckEnabled)
        assertEquals(42L, updateStore.lastCheckMs)
        assertEquals("cached", updateStore.cachedReleaseJson)
        assertEquals("v0.1.0", updateStore.dismissedTag)

        assertTrue(pluginStorage.plugins.getValue("com.example.clock").enabled)
        assertEquals(listOf("com.example.clock" to true), pluginStorage.setEnabledCalls)
        assertEquals(listOf("com.example.clock"), pluginStorage.savePrefsCalls)

        assertFalse(pluginStorage.prefsByPlugin.containsKey("com.example.uninstalled"))
        assertFalse(pluginStorage.plugins.containsKey("com.example.uninstalled"))

        val savedJson = JSONObject(pluginStorage.prefsByPlugin.getValue("com.example.clock"))
        assertEquals(true, savedJson.getBoolean("enabled_feature"))
        assertEquals(7, savedJson.getInt("count"))
        assertEquals(9_000_000_000L, savedJson.getLong("big_num"))
        assertEquals(2.5, savedJson.getDouble("scale"), 0.0001)
        assertEquals("custom", savedJson.getString("label"))
        val savedTags = savedJson.getJSONArray("tags")
        assertEquals(2, savedTags.length())
        assertEquals(setOf("one", "two"), setOf(savedTags.getString(0), savedTags.getString(1)))
    }
}
