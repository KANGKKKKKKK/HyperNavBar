package io.github.NotWayOut.MIUINavBar.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.NotWayOut.MIUINavBar.R
import io.github.NotWayOut.MIUINavBar.config.HomeHandleSettings
import io.github.NotWayOut.MIUINavBar.gesture.horizontalFollowOffset
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** In-app illustration, independent of the SystemUI hook and safe to try before activation. */
@Composable
internal fun GesturePreview(settings: HomeHandleSettings, canDrag: Boolean = false, home: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    val text = MiuixTheme.textStyles
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val dimensions = remember(context, configuration) { systemHandleDimensions(context) }
    // Map physical screen pixels into the preview's width; do not stretch thickness separately.
    val screenWidthPx = remember(context, configuration) {
        context.getSystemService(android.view.WindowManager::class.java)
            .maximumWindowMetrics.bounds.width().toFloat().coerceAtLeast(1f)
    }
    val scope = rememberCoroutineScope()
    val motion = remember(canDrag) { PreviewMotion() }

    DisposableEffect(motion) { onDispose { motion.returnJob?.cancel() } }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.preview_title), style = text.title4)
            Text(
                text = stringResource(
                    when {
                        canDrag -> R.string.preview_drag_hint
                        home -> R.string.preview_enable_hint
                        else -> R.string.preview_style_hint
                    },
                ),
                style = text.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
            Text(
                stringResource(if (dimensions.fallback) R.string.preview_dimensions_fallback else R.string.preview_dimensions_system),
                style = text.footnote1, color = colors.onSurfaceVariantSummary,
            )
            val trackShape = RoundedCornerShape(16.dp)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (home) 68.dp else 48.dp)
                    .clip(trackShape)
                    .background(Brush.horizontalGradient(listOf(colors.primary.copy(alpha = 0.16f), colors.primary.copy(alpha = 0.06f))))
                    .border(1.dp, colors.primary.copy(alpha = 0.10f), trackShape),
                contentAlignment = Alignment.Center,
            ) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val ratio = (widthPx / screenWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val limitX = minOf(screenWidthPx * 0.2f, with(density) { 96.dp.toPx() }) * ratio
                val returnMs = settings.xyAnimDuration.coerceIn(0, 3000).toInt()
                val gesture = if (canDrag) Modifier.pointerInput(motion, limitX, returnMs) {
                    var travelled = 0f
                    var previousOffset = 0f
                    fun settle() {
                        motion.returnJob?.cancel()
                        motion.returnJob = scope.launch {
                            animate(motion.offset, 0f, animationSpec = tween(returnMs, easing = CubicBezierEasing(0.39f, 1.58f, 0.44f, 1.07f))) { value, _ ->
                                motion.offset = value
                            }
                        }
                    }
                    detectHorizontalDragGestures(
                        onDragStart = {
                            motion.returnJob?.cancel()
                            previousOffset = motion.offset
                            travelled = 0f
                        },
                        onDragEnd = { settle() },
                        onDragCancel = { settle() },
                        onHorizontalDrag = { _, dx ->
                            travelled += dx
                            motion.offset = (previousOffset + horizontalFollowOffset(travelled, limitX))
                                .coerceIn(-limitX, limitX)
                        },
                    )
                } else Modifier
                Box(Modifier.matchParentSize().then(gesture), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        val geometry = previewGeometry(size.width, size.height, 8.dp.toPx(),
                            dimensions.widthPx * ratio, dimensions.heightPx * ratio,
                            settings.scaleX, settings.scaleY,
                            settings.offsetX * ratio + motion.offset, settings.offsetY * ratio)
                        if (geometry.width > 0f && geometry.height > 0f) drawRoundRect(colors.onSurface,
                            topLeft = Offset(geometry.x, geometry.y),
                            size = Size(geometry.width, geometry.height),
                            cornerRadius = CornerRadius(geometry.height / 2f),
                            alpha = (1f - settings.transDegree / 100f).coerceIn(0f, 1f))
                    }
                }
            }
        }
    }
}

private class PreviewMotion {
    var offset by mutableFloatStateOf(0f)
    var returnJob: Job? = null
}
