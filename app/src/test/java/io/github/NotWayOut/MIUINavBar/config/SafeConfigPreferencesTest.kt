package io.github.NotWayOut.MIUINavBar.config

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class SafeConfigPreferencesTest {
    private var commits = 0
    private var edits = 0
    private val values = mapOf<String, Any>(KEY_HOME_HANDLE_ANIM to "true")
    private val editor = Proxy.newProxyInstance(
        SharedPreferences.Editor::class.java.classLoader,
        arrayOf(SharedPreferences.Editor::class.java),
    ) { proxy, method, _ ->
        when (method.name) {
            "commit" -> { commits++; true }
            "apply" -> { commits++; null }
            else -> proxy
        }
    } as SharedPreferences.Editor
    private val delegate = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader,
        arrayOf(SharedPreferences::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "edit" -> { edits++; editor }
            "getAll" -> values
            else -> error("Unexpected method: ${method.name}")
        }
    } as SharedPreferences

    @Test fun disconnectedPreferencesRejectEditsAndStillReadSafely() {
        val prefs = SafeConfigPreferences(delegate) { false }
        assertFalse(prefs.getBoolean(KEY_HOME_HANDLE_ANIM, true))
        assertThrows(IllegalStateException::class.java) { prefs.edit() }
        assertEquals(0, edits)
        assertEquals(0, commits)
    }

    @Test fun disconnectedEditorCannotCommitEvenThroughChainedMutators() {
        var connected = true
        val prefs = SafeConfigPreferences(delegate) { connected }
        val guarded = prefs.edit()
        assertSame(guarded, guarded.putBoolean("b", true))
        assertSame(guarded, guarded.putInt("i", 1))
        assertSame(guarded, guarded.putLong("l", 1L))
        assertSame(guarded, guarded.putFloat("f", 1f))
        assertSame(guarded, guarded.putString("s", "s"))
        assertSame(guarded, guarded.putStringSet("set", mutableSetOf("s")))
        assertSame(guarded, guarded.remove("s"))
        assertSame(guarded, guarded.clear())
        connected = false
        assertThrows(IllegalStateException::class.java) { guarded.commit() }
        assertThrows(IllegalStateException::class.java) { guarded.apply() }
        assertEquals(0, commits)
        connected = true
        assertTrue(prefs.edit().putBoolean("b", false).commit())
        assertEquals(1, commits)
    }
}
