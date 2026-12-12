package io.github.NotWayOut.MIUINavBar.hook

/** No permanent HOME cache: resolve on top/unlock events, never on touch-move frames. */
internal class LauncherState<T : Any> {
    private var initialized = false
    private var lastTop: T? = null
    private var lastSmallWindow = false
    var launcherPackage: String? = null
        private set
    var isInHome = false
        private set
    var blurActive = false
        private set

    fun update(top: T?, topPackage: String?, inSmallWindow: Boolean, resolveHome: () -> String?): Boolean {
        // Resolution MUST precede top-event deduplication: the same top can acquire/lose HOME.
        val launcher = resolveHome()?.takeUnless {
            it.isBlank() || it == "android" || it == "com.android.systemui"
        }
        val launcherChanged = launcherPackage != launcher
        val changed = !initialized || lastTop != top || lastSmallWindow != inSmallWindow || launcherChanged
        if (launcherChanged) blurActive = false
        launcherPackage = launcher
        isInHome = topPackage != null && launcher != null && topPackage == launcher
        lastTop = top
        lastSmallWindow = inSmallWindow
        initialized = true
        return changed
    }

    /** An unauthenticated visual hint, not proof of the sender's identity or authorization. */
    fun setBlurHint(active: Boolean) {
        blurActive = launcherPackage != null && active
    }
}
