package io.github.NotWayOut.MIUINavBar.config

import org.junit.Assert.*
import org.junit.Test

class ConfigSchemaTest {
    @Test fun defaultsAndAllBoundsAreStable() {
        val snapshot = ConfigSchema.normalize(emptyMap<String, Any>())
        assertEquals(30, snapshot.size)
        assertTrue(ConfigSchema.booleanDefaults.values.all { !it })
        for ((key, spec) in ConfigSchema.integers) {
            assertEquals(spec.default, snapshot[key])
            assertEquals(spec.range.first, ConfigSchema.intValue(key, Int.MIN_VALUE))
            assertEquals(spec.range.last, ConfigSchema.intValue(key, Int.MAX_VALUE))
            for (invalid in listOf(null, "100", 100L, 1.5, true, Float.NaN)) {
                assertEquals(spec.default, ConfigSchema.intValue(key, invalid))
            }
            assertEquals(spec.range.first, ConfigSchema.validateImport(mapOf(key to spec.range.first), false)[key])
            assertEquals(spec.range.last, ConfigSchema.validateImport(mapOf(key to spec.range.last), false)[key])
            assertThrows(IllegalArgumentException::class.java) {
                ConfigSchema.validateImport(mapOf(key to spec.range.last + 1), false)
            }
            assertThrows(IllegalArgumentException::class.java) {
                ConfigSchema.validateImport(mapOf(key to spec.range.first - 1), false)
            }
        }
    }

    @Test fun badBooleanTypesRecoverOnlyOnRead() {
        for (key in ConfigSchema.booleanDefaults.keys.filter { it in ConfigSchema.backupKeys }) {
            for (value in listOf(null, "true", 1, 0L)) {
                assertFalse(ConfigSchema.booleanValue(key, value))
                assertThrows(IllegalArgumentException::class.java) {
                    ConfigSchema.validateImport(mapOf(key to value), false)
                }
            }
        }
    }

    @Test fun schemaRangesAndDefaultsMatchLegacy() {
        val expected = mapOf(
            "transdegree" to (30 to (0..100)), "scalex" to (100 to (0..200)),
            "scaley" to (100 to (0..200)), "offsetx" to (0 to (-1000..1000)),
            "offsety" to (0 to (-15..50)), "duration_alpha" to (600 to (0..3000)),
            "duration_scale" to (600 to (0..3000)), "duration_xy" to (600 to (0..3000)),
        )
        for (state in HomeHandleState.entries) for ((field, pair) in expected) {
            val spec = ConfigSchema.integers.getValue("home_handle_setting_${field}_${state.suffix}")
            assertEquals(pair.first, spec.default)
            assertEquals(pair.second, spec.range)
        }
    }
}
