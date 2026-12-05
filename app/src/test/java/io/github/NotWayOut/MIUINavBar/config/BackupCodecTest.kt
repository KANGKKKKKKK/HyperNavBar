package io.github.NotWayOut.MIUINavBar.config

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupCodecTest {
    private fun legacy(content: String) = """[{"name":"chen_main_settings","content":$content}]"""

    @Test fun emptyPreferencesExportACompleteRoundTrippableSnapshot() {
        val defaults = ConfigSchema.normalize(emptyMap<String, Any>()).filterKeys { it in ConfigSchema.backupKeys }
        assertEquals(defaults, BackupCodec.decode(BackupCodec.encode(emptyMap<String, Any>())))
        val customized = defaults.toMutableMap().apply {
            put(KEY_HIDE_LAUNCHER_ICON, true)
            put("home_handle_setting_offsety_home", -15)
        }
        assertEquals(customized.filterKeys { it in ConfigSchema.backupKeys }, BackupCodec.decode(BackupCodec.encode(customized)))
    }

    @Test fun launcherIconNeverMigratesFromEitherFormat() {
        val encoded = JSONObject(BackupCodec.encode(mapOf(KEY_HIDE_LAUNCHER_ICON to true)))
        assertFalse(encoded.getJSONObject("content").has(KEY_HIDE_LAUNCHER_ICON))
        encoded.getJSONObject("content").put(KEY_HIDE_LAUNCHER_ICON, true)
        assertFalse(BackupCodec.decode(encoded.toString()).containsKey(KEY_HIDE_LAUNCHER_ICON))
        assertEquals(mapOf(KEY_HOME_HANDLE_ANIM to true), BackupCodec.decode(legacy(
            """{"chen_home_handle_anim":true,"hide_launcher_icon":true}"""
        )))
    }

    @Test fun sparseLegacyBackupDoesNotResetMissingSettings() {
        val patch = BackupCodec.decode(legacy("""{"chen_home_handle_anim":true,"unrelated":"ignored"}"""))
        assertEquals(mapOf(KEY_HOME_HANDLE_ANIM to true), patch)
        val existing = ConfigSchema.normalize(emptyMap<String, Any>()).toMutableMap()
        existing[KEY_HOME_HANDLE_BLUR_EFFECT] = true
        existing.putAll(patch)
        assertEquals(true, existing[KEY_HOME_HANDLE_BLUR_EFFECT])
    }

    @Test fun rejectsAllInvalidRecognizedFieldsBeforeCallerCanApply() {
        val existing = mutableMapOf<String, Any>(KEY_HOME_HANDLE_ANIM to false)
        for (invalid in listOf("null", "\"5\"", "5.0", "3001", "-1", "true", "2147483648")) {
            assertThrows(IllegalArgumentException::class.java) {
                existing.putAll(BackupCodec.decode(legacy(
                    """{"chen_home_handle_anim":true,"home_handle_setting_duration_xy_home":$invalid}"""
                )))
            }
            assertEquals(mapOf(KEY_HOME_HANDLE_ANIM to false), existing)
        }
    }

    @Test fun rejectsIncompleteSnapshotsUnknownVersionsDuplicatesAndTrailingGarbage() {
        val json = JSONObject(BackupCodec.encode(emptyMap<String, Any>()))
        json.getJSONObject("content").remove(KEY_HOME_HANDLE_ANIM)
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(json.toString()) }
        json.put("version", 2)
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(json.toString()) }
        val group = """{"name":"chen_main_settings","content":{"chen_home_handle_anim":true}}"""
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode("[$group,$group]") }
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode("[$group] trailing") }
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode("[]") }
    }

    @Test fun enforcesActualByteLimitAndStrictUtf8() {
        val exact = ByteArray(BackupCodec.MAX_BYTES) { 32 }
        assertEquals(exact.size, BackupCodec.readBounded(ByteArrayInputStream(exact)).length)
        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.readBounded(ByteArrayInputStream(ByteArray(BackupCodec.MAX_BYTES + 1)))
        }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            BackupCodec.readBounded(ByteArrayInputStream(byteArrayOf(0xc3.toByte(), 0x28)))
        }
    }
}
