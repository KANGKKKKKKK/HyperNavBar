package io.github.NotWayOut.MIUINavBar.ui

/** Pure preview geometry in pixels. Scaling changes length/thickness, not round-cap aspect ratio. */
internal data class PreviewGeometry(val width: Float, val height: Float, val x: Float, val y: Float)

internal fun previewGeometry(
    viewportWidth: Float, viewportHeight: Float, inset: Float,
    handleWidth: Float, handleHeight: Float, scaleX: Float, scaleY: Float,
    offsetX: Float, offsetY: Float,
): PreviewGeometry {
    fun Float.safe() = if (isFinite()) coerceAtLeast(0f) else 0f
    fun Float.position() = if (isFinite()) this else 0f
    val vw = viewportWidth.safe()
    val vh = viewportHeight.safe()
    val margin = inset.safe().coerceAtMost(minOf(vw, vh) / 2f)
    val w = (handleWidth.safe() * scaleX.safe()).coerceIn(0f, vw - margin * 2f)
    val h = (handleHeight.safe() * scaleY.safe()).coerceIn(0f, vh - margin * 2f)
    val limitX = ((vw - w) / 2f - margin).coerceAtLeast(0f)
    val limitY = ((vh - h) / 2f - margin).coerceAtLeast(0f)
    return PreviewGeometry(w, h,
        (vw - w) / 2f + offsetX.position().coerceIn(-limitX, limitX),
        (vh - h) / 2f + offsetY.position().coerceIn(-limitY, limitY))
}
