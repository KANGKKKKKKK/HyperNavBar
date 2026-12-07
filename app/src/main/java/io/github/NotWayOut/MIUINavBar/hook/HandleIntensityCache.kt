package io.github.NotWayOut.MIUINavBar.hook

import java.lang.reflect.Field
import java.lang.reflect.Modifier

/** Optional ROM optimization: repainting must not depend on this private cache existing. */
internal class HandleIntensityCache {
    private val fields = mutableMapOf<Class<*>, Field?>()

    fun invalidate(handle: Any): Boolean {
        val type = handle.javaClass
        // containsKey also caches a missing field, avoiding reflection on every input event.
        if (!fields.containsKey(type)) fields[type] = find(type)
        val field = fields[type] ?: return false
        return runCatching { field.setFloat(handle, Float.NaN) }.isSuccess
    }

    private fun find(type: Class<*>): Field? {
        var owner: Class<*>? = type
        while (owner != null) {
            val field = try {
                owner.getDeclaredField("mDarkIntensity")
            } catch (_: NoSuchFieldException) {
                owner = owner.superclass
                continue
            } catch (_: SecurityException) {
                return null
            }
            if (field.type != Float::class.javaPrimitiveType ||
                Modifier.isStatic(field.modifiers) || Modifier.isFinal(field.modifiers)) return null
            return runCatching { field.apply { isAccessible = true } }.getOrNull()
        }
        return null
    }
}
