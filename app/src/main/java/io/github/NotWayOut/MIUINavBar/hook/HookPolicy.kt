package io.github.NotWayOut.MIUINavBar.hook

/** Android-free decisions shared by the hook and its JVM regression tests. */
internal object HookPolicy {
    // The handle's module-owned alpha/scale may legally be zero; only system hiding blocks input.
    fun canPress(attached: Boolean, shown: Boolean, windowVisible: Boolean,
                 systemHidden: Boolean, parentsVisible: Boolean): Boolean =
        attached && shown && windowVisible && !systemHidden && parentsVisible

    // The process owns one monitor/handle. Secondary displays must never replace either.
    fun supportsDisplay(displayId: Int?): Boolean = displayId == 0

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
