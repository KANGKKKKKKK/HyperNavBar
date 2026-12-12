package io.github.NotWayOut.MIUINavBar.hook

import android.content.SharedPreferences
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_ANIM
import io.github.NotWayOut.MIUINavBar.config.readConfigBoolean

/** The real read-only store listener and broadcasts converge here, on the main thread. */
internal class HandleConfigRefresh(
    private val prefs: SharedPreferences,
    private val onMain: (() -> Unit) -> Unit,
    private val postDelayed: (Runnable, Long) -> Boolean,
    private val markDirty: () -> Unit,
    private val onEnabled: (Boolean) -> Unit,
    private val refresh: () -> Unit,
    private val onRegistrationFailure: (Throwable) -> Unit,
) {
    private var pending = false
    // Keep a strong reference. All keys, including null for clear/batched changes, invalidate.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> invalidate() }
    private val task = Runnable {
        pending = false
        reconcileEnabled()
        refresh()
    }

    fun register(): Boolean = try {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        true
    } catch (error: Throwable) {
        onRegistrationFailure(error)
        false
    }

    fun invalidate() = onMain {
        markDirty()
        enqueue()
    }

    /** A blur hint changes no configuration values, but still reconciles the master switch. */
    fun request() = onMain { enqueue() }

    /** Also used by color setters/refreshes; callers must be on the main thread. */
    fun reconcileEnabled(): Boolean {
        val enabled = readConfigBoolean(prefs, KEY_HOME_HANDLE_ANIM)
        onEnabled(enabled)
        return enabled
    }

    private fun enqueue() {
        // Restore immediately even with no ready handle, during dragging, or while system-hidden.
        // Read NOW on main, never capture a value from the remote listener's calling thread.
        reconcileEnabled()
        if (!pending) {
            pending = true
            // First notification owns the deadline. Later notifications never postpone it.
            if (!postDelayed(task, 50L)) pending = false
        }
    }
}
