package io.github.NotWayOut.MIUINavBar.hook

/** Android-free decisions shared by the hook and its JVM regression tests. */
internal object HookPolicy {
    // The handle's module-owned alpha/scale may legally be zero; only system hiding blocks input.
    fun canPress(attached: Boolean, shown: Boolean, windowVisible: Boolean,
                 systemHidden: Boolean, parentsVisible: Boolean): Boolean =
        attached && shown && windowVisible && !systemHidden && parentsVisible

    // External RenderNode/ViewPropertyAnimator writes can bypass public View setters.
    // Only clear a previously observed system hide; never latch module-owned zero values.
    fun reconcileSystemHidden(hidden: Boolean, actual: Float): Boolean =
        hidden && !(actual > 0f)

    fun duration(value: Long, doubled: Boolean = false): Long =
        value.coerceIn(0L, 3000L) * if (doubled) 2 else 1

    fun useBlur(requested: Boolean, supported: Boolean, rotation: Int,
                forceHomeAlpha: Boolean, launcherBlurActive: Boolean): Boolean =
        requested && supported && rotation == 0 && !forceHomeAlpha && !launcherBlurActive

    fun defaultReturn(type: Class<*>): Any? = when (type) {
        java.lang.Boolean.TYPE -> false
        java.lang.Byte.TYPE -> 0.toByte()
        java.lang.Short.TYPE -> 0.toShort()
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        java.lang.Float.TYPE -> 0f
        java.lang.Double.TYPE -> 0.0
        java.lang.Character.TYPE -> '\u0000'
        else -> null
    }
}
