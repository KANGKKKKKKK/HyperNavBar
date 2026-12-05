package io.github.NotWayOut.MIUINavBar.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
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
    val scope = rememberCoroutineScope()
    val motion = remember(canDrag) { PreviewMotion() }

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
                val heightPx = with(density) { maxHeight.toPx() }
                val limitX = widthPx * 0.26f
                val baseX = settings.offsetX.coerceIn(-limitX, limitX)
                val baseY = settings.offsetY.coerceIn(-heightPx * 0.30f, heightPx * 0.30f)
                val returnMs = settings.xyAnimDuration.coerceIn(0, 900).toInt()
                val gesture = if (canDrag) Modifier.pointerInput(motion, limitX, returnMs) {
                    var travelled = 0f
                    var previousOffset = 0f
                    fun settle() {
                        motion.returnJob = scope.launch {
                            animate(motion.offset, 0f, animationSpec = tween(returnMs)) { value, _ ->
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
                    Box(
                        Modifier.size(62.dp, 4.dp).graphicsLayer {
                            translationX = (baseX + motion.offset).coerceIn(-limitX, limitX)
                            translationY = baseY
                            scaleX = settings.scaleX
                            scaleY = settings.scaleY
                            alpha = 1f - settings.transDegree / 100f
                        }.background(colors.onSurface, CircleShape),
                    )
                }
            }
        }
    }
}

private class PreviewMotion {
    var offset by mutableFloatStateOf(0f)
    var returnJob: Job? = null
}
