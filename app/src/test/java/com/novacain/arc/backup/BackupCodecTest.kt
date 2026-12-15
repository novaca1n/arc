package com.novacain.arc.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupCodecTest {

    private val codec: BackupCodec = JsonBackupCodec()

    @Test
    fun roundTripPreservesAllSixTypedPrefValues() {
        val original = BackupDocument(
            schemaVersion = BackupDocument.CURRENT_SCHEMA_VERSION,
            exportedAt = "2026-12-15T14:00:00Z",
            appVersion = "0.1.0-alpha5",
            appSettings = AppSettingsBackup(autoCheckEnabled = false),
            plugins = mapOf(
                "com.example.clock" to PluginBackupEntry(
                    enabled = true,
                    prefs = mapOf(
                        "bool_true" to TypedPrefValue.BoolVal(true),
                        "bool_false" to TypedPrefValue.BoolVal(false),
                        "int_val" to TypedPrefValue.IntVal(42),
                        "int_neg" to TypedPrefValue.IntVal(-7),
                        "long_large" to TypedPrefValue.LongVal(9_876_543_210L),
                        "long_small" to TypedPrefValue.LongVal(123L),
                        "float_val" to TypedPrefValue.FloatVal(3.25f),
                        "string_val" to TypedPrefValue.StringVal("hello arc"),
                        "string_set_val" to TypedPrefValue.StringSetVal(setOf("alpha", "beta", "gamma")),
                        "string_set_empty" to TypedPrefValue.StringSetVal(emptySet()),
                    ),
                ),
                "com.example.empty" to PluginBackupEntry(
                    enabled = false,
                    prefs = emptyMap(),
                ),
            ),
        )

        val serialized = codec.serialize(original)
        val fromString = codec.deserialize(serialized)
        val fromStream = codec.deserialize(ByteArrayInputStream(serialized.toByteArray(Charsets.UTF_8)))

        for (decoded in listOf(fromString, fromStream)) {
            assertEquals(BackupDocument.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
            assertEquals("2026-12-15T14:00:00Z", decoded.exportedAt)
            assertEquals("0.1.0-alpha5", decoded.appVersion)
            assertEquals(AppSettingsBackup(autoCheckEnabled = false), decoded.appSettings)
            assertEquals(setOf("com.example.clock", "com.example.empty"), decoded.plugins.keys)

            val clockEntry = decoded.plugins.getValue("com.example.clock")
            assertEquals(true, clockEntry.enabled)

            val prefs = clockEntry.prefs
            assertTrue(prefs["bool_true"] is TypedPrefValue.BoolVal)
            assertEquals(TypedPrefValue.BoolVal(true), prefs["bool_true"])
            assertEquals(TypedPrefValue.BoolVal(false), prefs["bool_false"])

            assertTrue(prefs["int_val"] is TypedPrefValue.IntVal)
            assertEquals(TypedPrefValue.IntVal(42), prefs["int_val"])
            assertEquals(TypedPrefValue.IntVal(-7), prefs["int_neg"])

            assertTrue(prefs["long_large"] is TypedPrefValue.LongVal)
            assertEquals(TypedPrefValue.LongVal(9_876_543_210L), prefs["long_large"])
            assertTrue(prefs["long_small"] is TypedPrefValue.LongVal)
            assertEquals(TypedPrefValue.LongVal(123L), prefs["long_small"])

            assertTrue(prefs["float_val"] is TypedPrefValue.FloatVal)
            assertEquals(3.25f, (prefs["float_val"] as TypedPrefValue.FloatVal).value, 0.0001f)

            assertTrue(prefs["string_val"] is TypedPrefValue.StringVal)
            assertEquals(TypedPrefValue.StringVal("hello arc"), prefs["string_val"])

            assertTrue(prefs["string_set_val"] is TypedPrefValue.StringSetVal)
            assertEquals(
                TypedPrefValue.StringSetVal(setOf("alpha", "beta", "gamma")),
                prefs["string_set_val"],
            )
            assertTrue(prefs["string_set_empty"] is TypedPrefValue.StringSetVal)
            assertEquals(TypedPrefValue.StringSetVal(emptySet()), prefs["string_set_empty"])

            val emptyEntry = decoded.plugins.getValue("com.example.empty")
            assertEquals(false, emptyEntry.enabled)
            assertTrue(emptyEntry.prefs.isEmpty())
        }
    }

    @Test
    fun rejectsMalformedOrBrokenJson() {
        val malformedInputs = listOf(
            "",
            "   \n\t ",
            "{not valid json",
            "{\"schemaVersion\": 1",
            "[1, 2, 3]",
        )

        for (bad in malformedInputs) {
            assertThrows(BackupCodecException.InvalidJson::class.java) {
                codec.deserialize(bad)
            }
            assertThrows(BackupCodecException.InvalidJson::class.java) {
                codec.deserialize(ByteArrayInputStream(bad.toByteArray(Charsets.UTF_8)))
            }
        }
    }

    @Test
    fun rejectsMissingRequiredFieldsAndInvalidEntries() {
        val invalidPayloads = listOf(
            // Missing appSettings
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "plugins": {}
            }
            """.trimIndent(),
            // Missing plugins
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true }
            }
            """.trimIndent(),
            // Missing exportedAt
            """
            {
              "schemaVersion": 1,
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true },
              "plugins": {}
            }
            """.trimIndent(),
            // Blank exportedAt
            """
            {
              "schemaVersion": 1,
              "exportedAt": "   ",
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true },
              "plugins": {}
            }
            """.trimIndent(),
            // Missing autoCheckEnabled in appSettings
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "appSettings": {},
              "plugins": {}
            }
            """.trimIndent(),
            // Plugin entry missing enabled
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true },
              "plugins": {
                "com.example.p1": { "prefs": {} }
              }
            }
            """.trimIndent(),
            // Invalid pref entry (missing value)
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true },
              "plugins": {
                "com.example.p1": {
                  "enabled": true,
                  "prefs": {
                    "k": { "type": "int" }
                  }
                }
              }
            }
            """.trimIndent(),
            // Invalid pref entry (unknown type)
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true },
              "plugins": {
                "com.example.p1": {
                  "enabled": true,
                  "prefs": {
                    "k": { "type": "double", "value": 1.5 }
                  }
                }
              }
            }
            """.trimIndent(),
            // Invalid pref entry (mismatched value type)
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true },
              "plugins": {
                "com.example.p1": {
                  "enabled": true,
                  "prefs": {
                    "k": { "type": "int", "value": "not_an_int" }
                  }
                }
              }
            }
            """.trimIndent(),
            // Invalid string_set element
            """
            {
              "schemaVersion": 1,
              "exportedAt": "2026-12-15T14:00:00Z",
              "appVersion": "0.1.0",
              "appSettings": { "autoCheckEnabled": true },
              "plugins": {
                "com.example.p1": {
                  "enabled": true,
                  "prefs": {
                    "k": { "type": "string_set", "value": ["ok", 123] }
                  }
                }
              }
            }
            """.trimIndent(),
        )

        for (payload in invalidPayloads) {
            assertThrows(BackupCodecException.InvalidEntry::class.java) {
                codec.deserialize(payload)
            }
        }
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        for (badVersion in listOf(0, 2, -1)) {
            val json = """
                {
                  "schemaVersion": $badVersion,
                  "exportedAt": "2026-12-15T14:00:00Z",
                  "appVersion": "0.1.0",
                  "appSettings": { "autoCheckEnabled": true },
                  "plugins": {}
                }
            """.trimIndent()

            val ex = assertThrows(BackupCodecException.UnsupportedSchemaVersion::class.java) {
                codec.deserialize(json)
            }
            assertEquals(badVersion, ex.version)
        }
    }

    @Test
    fun rejectsInputLargerThanTwoMegabytes() {
        val oversizedBytes = ByteArray(BackupCodec.MAX_BACKUP_BYTES + 1) { ' '.code.toByte() }
        val streamEx = assertThrows(BackupCodecException.FileTooLarge::class.java) {
            codec.deserialize(ByteArrayInputStream(oversizedBytes))
        }
        assertEquals(BackupCodec.MAX_BACKUP_BYTES, streamEx.maxBytes)

        val oversizedString = " ".repeat(BackupCodec.MAX_BACKUP_BYTES + 1)
        val stringEx = assertThrows(BackupCodecException.FileTooLarge::class.java) {
            codec.deserialize(oversizedString)
        }
        assertEquals(BackupCodec.MAX_BACKUP_BYTES, stringEx.maxBytes)

        val customLimitBytes = ByteArray(65) { 'a'.code.toByte() }
        val customEx = assertThrows(BackupCodecException.FileTooLarge::class.java) {
            codec.deserialize(ByteArrayInputStream(customLimitBytes), maxBytes = 64)
        }
        assertEquals(64, customEx.maxBytes)
    }
}
