package io.github.NotWayOut.MIUINavBar.ui

import android.content.Context

internal data class SystemHandleDimensions(val widthPx: Float, val heightPx: Float, val fallback: Boolean)

/** AOSP NavigationHandle draws a round rect of width navigation_home_handle_width and height 2*radius.
 * OEM/private/missing resources are not guessed: fall back explicitly to AOSP 108dp x 4dp.
 * This is a resource-based illustration, not a capture of the hooked View or its runtime transforms.
 */
internal fun systemHandleDimensions(context: Context): SystemHandleDimensions {
    val density = context.resources.displayMetrics.density
    return runCatching {
        val resources = context.createPackageContext("com.android.systemui", 0).resources
        fun dimension(name: String): Float {
            val id = resources.getIdentifier(name, "dimen", "com.android.systemui")
            require(id != 0)
            return resources.getDimension(id).also { require(it.isFinite() && it > 0f) }
        }
        SystemHandleDimensions(dimension("navigation_home_handle_width"),
            2f * dimension("navigation_handle_radius"), false)
    }.getOrElse { SystemHandleDimensions(108f * density, 4f * density, true) }
}
