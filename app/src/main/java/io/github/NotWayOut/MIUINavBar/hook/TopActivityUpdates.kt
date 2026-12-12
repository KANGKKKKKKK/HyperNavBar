package io.github.NotWayOut.MIUINavBar.hook

import java.lang.reflect.Method

/** Shared by the selected observer notification hook and unlock, with all state on main. */
internal class TopActivityUpdates<O : Any, T : Any>(
    private val launcherState: LauncherState<T>,
    private val onMain: (() -> Unit) -> Unit,
    private val readTop: (O?) -> T?,
    private val topPackage: (T) -> String?,
    private val readSmallWindow: (O?) -> Boolean,
    private val resolveHome: (O?) -> String?,
    private val onChanged: (O?) -> Unit,
) {
    private var observer: O? = null

    fun onNotification(current: O) = onMain {
        observer = current
        update(current, force = false)
    }

    fun onUserPresent() = onMain { update(observer, force = true) }

    private fun update(current: O?, force: Boolean) {
        // Read the observer/store on main, not a stale snapshot captured by a binder callback.
        val top = readTop(current)
        val changed = launcherState.update(top, top?.let(topPackage), readSmallWindow(current)) {
            resolveHome(current)
        }
        if (changed || force) onChanged(current)
    }

    companion object {
        /** One hook only. Pre-U keeps MiuiActivityUtil's exact no-argument notification path. */
        fun notificationMethod(clazz: Class<*>, isAboveU: Boolean): Method {
            if (!isAboveU) return clazz.getDeclaredMethod("notifyListeners")
            return try {
                // updateTopActivity, stack/freeform callbacks and initialization converge here.
                clazz.getDeclaredMethod("notifyListeners")
            } catch (_: NoSuchMethodException) {
                // Preserve the original U+ compatibility path only when the center is absent.
                clazz.declaredMethods.first { it.name == "onTaskMovedToFront" && it.parameterCount == 1 }
            }
        }
    }
}
