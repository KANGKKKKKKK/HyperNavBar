package io.github.NotWayOut.MIUINavBar.hook

/** Separate system visibility/animation factors from module-owned style values. */
internal class HandleVisualState {
    private val system = floatArrayOf(1f, 1f, 1f)
    private val module = floatArrayOf(1f, 1f, 1f)

    val hidden: Boolean get() = system.any { it <= 0f }
    fun moduleValue(axis: Int): Float = module[axis]
    fun combined(axis: Int): Float = system[axis] * module[axis]

    fun setSystem(axis: Int, value: Float): Float {
        system[axis] = valid(axis, value)
        return combined(axis)
    }

    fun setModule(axis: Int, value: Float): Float {
        module[axis] = valid(axis, value)
        return combined(axis)
    }

    /** A positive actual value while latched hidden came from a setter-bypassing restore. */
    fun reconcile(axis: Int, actual: Float): Boolean {
        if (system[axis] <= 0f && actual.isFinite() && actual > 0f) {
            system[axis] = 1f
            return true
        }
        return false
    }

    fun reset(alpha: Float, scaleX: Float, scaleY: Float) {
        floatArrayOf(alpha, scaleX, scaleY).forEachIndexed { axis, value ->
            system[axis] = valid(axis, value)
            module[axis] = 1f
        }
    }

    private fun valid(axis: Int, value: Float): Float = when {
        !value.isFinite() -> 0f
        axis == 0 -> value.coerceIn(0f, 1f)
        else -> value.coerceAtLeast(0f)
    }
}
