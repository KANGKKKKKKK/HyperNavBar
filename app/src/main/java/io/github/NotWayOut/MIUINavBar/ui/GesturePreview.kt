package io.github.NotWayOut.MIUINavBar.ui

import android.content.res.Configuration
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import io.github.NotWayOut.MIUINavBar.animation.HandleAnimationPolicy
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.NotWayOut.MIUINavBar.R
import io.github.NotWayOut.MIUINavBar.config.HomeHandleSettings
import io.github.NotWayOut.MIUINavBar.config.HomeHandleState
import io.github.NotWayOut.MIUINavBar.gesture.horizontalFollowOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** A custom-state page stays independent: drafts render immediately, without state simulation. */
@Composable
internal fun GesturePreview(settings: HomeHandleSettings, canDrag: Boolean = false, blurRequested: Boolean = false) {
    PreviewCard(settings, canDrag = canDrag, blurRequested = blurRequested)
}

/** In-app simulation only; never sends a system gesture or writes preferences. */
@Composable
internal fun GesturePreview(motion: HomePreviewMotion, enabled: Boolean, followsFinger: Boolean,
                            blurRequested: Boolean = false, forceAlphaAtHome: Boolean = false) {
    PreviewCard(motion.profiles.normal, canDrag = followsFinger, homeMotion = motion, enabled = enabled,
        blurRequested = blurRequested && !(forceAlphaAtHome && motion.phase == HomeHandleState.HOME))
}

@Composable
private fun PreviewCard(
    settings: HomeHandleSettings,
    canDrag: Boolean,
    homeMotion: HomePreviewMotion? = null,
    enabled: Boolean = true,
    blurRequested: Boolean = false,
) {
    val home = homeMotion != null
    val colors = MiuixTheme.colorScheme
    val text = MiuixTheme.textStyles
    val context = LocalContext.current
    // Keep a value snapshot so an in-place Configuration update also invalidates these keys.
    val configuration = Configuration(LocalConfiguration.current)
    val dimensions = remember(context, configuration) { systemHandleDimensions(context) }
    // Map physical screen pixels into the preview's width; do not stretch thickness separately.
    val screenWidthPx = remember(context, configuration) {
        context.getSystemService(android.view.WindowManager::class.java)
            .maximumWindowMetrics.bounds.width().toFloat().coerceAtLeast(1f)
    }
    val scope = rememberCoroutineScope()
    val drag = remember(canDrag) { PreviewDragMotion() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(homeMotion, drag, lifecycle, enabled) {
        fun stop() {
            homeMotion?.stop()
            drag.returnJob?.cancel()
            drag.offset = 0f
        }
        resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (!enabled || !resumed) stop()
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!resumed) stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.preview_title), style = text.title4)
            Text(
                text = stringResource(
                    when {
                        home && !enabled -> R.string.preview_enable_hint
                        home -> R.string.preview_gesture_hint
                        canDrag -> R.string.preview_drag_hint
                        else -> R.string.preview_style_hint
                    },
                ),
                style = text.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
            if (homeMotion != null) {
                Text(
                    text = stringResource(R.string.preview_current_state, stringResource(
                        when (homeMotion.phase) {
                            HomeHandleState.NORMAL -> R.string.normal_state_title
                            HomeHandleState.PRESSED -> R.string.pressed_state_title
                            HomeHandleState.HOME -> R.string.home_state_title
                        },
                    )),
                    style = text.footnote1,
                    color = colors.primary,
                )
                if (enabled) Text(
                    stringResource(if (canDrag) R.string.preview_follow_on else R.string.preview_follow_off),
                    style = text.footnote1, color = colors.onSurfaceVariantSummary,
                )
            }
            if (blurRequested) {
                Text(stringResource(R.string.preview_blur_notice), style = text.footnote1,
                    color = colors.onSurfaceVariantSummary)
            }
            if (dimensions.fallback) {
                Text(
                    stringResource(R.string.preview_dimensions_fallback),
                    style = text.footnote1, color = colors.onSurfaceVariantSummary,
                )
            }
            val trackShape = RoundedCornerShape(16.dp)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (home) 140.dp else 48.dp)
                    .clip(trackShape)
                    .background(Brush.horizontalGradient(listOf(colors.primary.copy(alpha = 0.16f), colors.primary.copy(alpha = 0.06f))))
                    .border(1.dp, colors.primary.copy(alpha = 0.10f), trackShape),
                contentAlignment = Alignment.Center,
            ) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val ratio = (widthPx / screenWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val limitX = minOf(screenWidthPx * 0.2f, with(density) { 96.dp.toPx() }) * ratio
                val slop = LocalViewConfiguration.current.touchSlop
                val swipeDistance = maxOf(with(density) { 32.dp.toPx() }, slop * 2f)
                val returnMs = previewDuration(settings.xyAnimDuration)
                // Split-screen/configuration changes need not recreate this composition. A resized
                // preview invalidates the old gesture, animations AND any pending HOME hold.
                DisposableEffect(homeMotion, configuration, constraints) {
                    onDispose { homeMotion?.stop() }
                }
                val gesture = when {
                    homeMotion != null && enabled && resumed -> Modifier.pointerInput(
                        homeMotion, canDrag, limitX, slop, swipeDistance, configuration, constraints,
                    ) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
                            // No expanded hit target: a gesture must actually start in this track.
                            if (down.position.x < 0f || down.position.x >= size.width ||
                                down.position.y < 0f || down.position.y >= size.height) return@awaitEachGesture
                            val epoch = homeMotion.down(down.id.value, down.position.x, down.position.y,
                                slop, swipeDistance, scope)
                            down.consume()
                            var primaryReleased = false
                            var completed = false
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    // Compose's synthetic ACTION_CANCEL releases are consumed. Check
                                    // this before UP; a native per-pointer cancellation is checked below.
                                    if (event.changes.any { it.isConsumed }) break
                                    val primary = event.changes.firstOrNull { it.id == down.id }
                                    if (!primaryReleased) {
                                        if (primary == null) break // Never hand off to another finger.
                                        when {
                                            primary.changedToUp() -> {
                                                // Android can cancel just this pointer with POINTER_UP |
                                                // FLAG_CANCELED, without Compose marking it consumed.
                                                // Read the public Android event only for the primary UP:
                                                // a cancelled secondary/outside pointer must not end ours.
                                                val native = event.motionEvent
                                                if (native != null && native.flags and MotionEvent.FLAG_CANCELED != 0) break
                                                homeMotion.up(epoch, primary.id.value, primary.position.x,
                                                    primary.position.y, scope)
                                                primaryReleased = true
                                            }
                                            primary.pressed -> homeMotion.move(epoch, primary.id.value,
                                                primary.position.x, primary.position.y, canDrag, limitX)
                                            else -> break
                                        }
                                    }
                                    // Main pass reaches the child before LazyColumn. Own both axes from
                                    // DOWN, even with follow disabled; only this track intercepts scrolling.
                                    event.changes.forEach { it.consume() }
                                    if (event.changes.none { it.pressed }) {
                                        completed = true
                                        break
                                    }
                                    // Drain only this track's remaining pointers, not touches that
                                    // started outside it (those can still scroll the parent list).
                                }
                            } finally {
                                if (!completed) homeMotion.cancelGesture(epoch, scope)
                            }
                        }
                    }
                    !home && canDrag && resumed -> Modifier.pointerInput(drag, limitX, returnMs) {
                        var travelled = 0f
                        var previousOffset = 0f
                        fun settle() {
                            drag.returnJob?.cancel()
                            drag.returnJob = scope.launch {
                                animate(drag.offset, 0f, animationSpec = tween(returnMs, easing = PreviewPositionEasing)) { value, _ ->
                                    drag.offset = value
                                }
                            }
                        }
                        // Preserve the custom pages' horizontal-only, immediate-draft preview.
                        detectHorizontalDragGestures(
                            onDragStart = {
                                drag.returnJob?.cancel()
                                previousOffset = drag.offset
                                travelled = 0f
                            },
                            onDragEnd = { settle() },
                            onDragCancel = { settle() },
                            onHorizontalDrag = { _, dx ->
                                travelled += dx
                                drag.offset = (previousOffset + horizontalFollowOffset(travelled, limitX))
                                    .coerceIn(-limitX, limitX)
                            },
                        )
                    }
                    else -> Modifier
                }
                Box(Modifier.matchParentSize().then(gesture), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        val visual = homeMotion?.visual
                        val geometry = previewGeometry(size.width, size.height, 8.dp.toPx(),
                            dimensions.widthPx * ratio, dimensions.heightPx * ratio,
                            visual?.scaleX ?: settings.scaleX, visual?.scaleY ?: settings.scaleY,
                            (visual?.offsetX ?: settings.offsetX) * ratio + (visual?.dragOffset ?: drag.offset),
                            (visual?.offsetY ?: settings.offsetY) * ratio)
                        if (geometry.width > 0f && geometry.height > 0f) drawRoundRect(colors.onSurface,
                            topLeft = Offset(geometry.x, geometry.y),
                            size = Size(geometry.width, geometry.height),
                            cornerRadius = CornerRadius(geometry.height / 2f),
                            alpha = (visual?.alpha ?: (1f - settings.transDegree / 100f)).coerceIn(0f, 1f))
                    }
                }
            }
            if (homeMotion != null) {
                PreviewDemoActions(homeMotion, scope, enabled = enabled && resumed)
            }
        }
    }
}

/** Compact on phones; measure translated/scaled labels before choosing the accessible fallback. */
@Composable
private fun PreviewDemoActions(motion: HomePreviewMotion, scope: CoroutineScope, enabled: Boolean) {
    val labels = listOf(
        stringResource(R.string.preview_demo_pressed),
        stringResource(R.string.preview_demo_home),
        stringResource(R.string.preview_demo_reset),
    )
    val style = MiuixTheme.textStyles.footnote1.copy(textAlign = TextAlign.Center)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val gap = 8.dp
    val horizontalPadding = 12.dp
    val widestLabelPx = labels.maxOf {
        measurer.measure(it, style = style, softWrap = false, maxLines = 1).size.width
    }
    val buttonWidthPx = maxOf(
        with(density) { 58.dp.roundToPx() },
        widestLabelPx + with(density) { horizontalPadding.roundToPx() } * 2,
    )
    // Keep real buttons (focus, keyboard and TalkBack) and the original preview state machine.
    val button: @Composable (Int, Modifier) -> Unit = { index, modifier ->
        TextButton(
            text = labels[index],
            onClick = {
                when (index) {
                    0 -> motion.demo(HomeHandleState.PRESSED, scope)
                    1 -> motion.demo(HomeHandleState.HOME, scope)
                    else -> motion.stop()
                }
            },
            enabled = enabled,
            modifier = modifier,
            textStyle = style,
            minHeight = 48.dp,
            cornerRadius = 12.dp,
            insideMargin = PaddingValues(horizontal = horizontalPadding, vertical = 10.dp),
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fitsInRow = previewActionsFitInRow(
            availableWidthPx = constraints.maxWidth,
            buttonWidthPx = buttonWidthPx,
            gapPx = with(density) { gap.roundToPx() },
        )
        if (fitsInRow) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                labels.indices.forEach { button(it, Modifier.weight(1f)) }
            }
        } else {
            // Do not squeeze or ellipsize large text; buttons can grow vertically as needed.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                labels.indices.forEach { button(it, Modifier.fillMaxWidth()) }
            }
        }
    }
}

internal fun previewActionsFitInRow(availableWidthPx: Int, buttonWidthPx: Int, gapPx: Int): Boolean =
    availableWidthPx.toLong() >= buttonWidthPx.toLong() * 3 + gapPx.toLong() * 2

internal data class HomePreviewProfiles(
    val normal: HomeHandleSettings,
    val pressed: HomeHandleSettings,
    val home: HomeHandleSettings,
) {
    operator fun get(state: HomeHandleState): HomeHandleSettings = when (state) {
        HomeHandleState.NORMAL -> normal
        HomeHandleState.PRESSED -> pressed
        HomeHandleState.HOME -> home
    }
}

/** Main-thread owner of preview animations; navigation can stop it before the exit fade finishes. */
internal class HomePreviewMotion(val profiles: HomePreviewProfiles) {
    val visual = PreviewVisual(profiles.normal)
    var phase by mutableStateOf(HomeHandleState.NORMAL)
        private set
    private val policy = PreviewGesturePolicy()
    private var animation: Job? = null
    private var dragOrigin = 0f

    fun down(id: Long, x: Float, y: Float, slop: Float, swipeDistance: Float, scope: CoroutineScope): Long {
        val epoch = policy.down(id, x, y, slop, swipeDistance)
        dragOrigin = visual.dragOffset
        transition(epoch, scope)
        return epoch
    }

    fun move(epoch: Long, id: Long, x: Float, y: Float, followsFinger: Boolean, limitX: Float) {
        val dx = policy.move(epoch, id, x, y) ?: return
        if (followsFinger) {
            visual.dragOffset = (dragOrigin + horizontalFollowOffset(dx, limitX)).coerceIn(-limitX, limitX)
        }
    }

    fun up(epoch: Long, id: Long, x: Float, y: Float, scope: CoroutineScope) {
        if (policy.up(epoch, id, x, y) != null) transition(epoch, scope)
    }

    fun cancelGesture(epoch: Long, scope: CoroutineScope) {
        if (policy.cancel(epoch)) transition(policy.generation, scope)
    }

    fun demo(state: HomeHandleState, scope: CoroutineScope) {
        transition(policy.demo(state), scope)
    }

    fun stop() {
        policy.cancel()
        animation?.cancel()
        animation = null
        phase = HomeHandleState.NORMAL
        visual.snapTo(profiles.normal)
    }

    private fun transition(epoch: Long, scope: CoroutineScope) {
        animation?.cancel() // Includes the old HOME hold/reset, not just the drawing animation.
        val target = policy.phase
        phase = target
        animation = scope.launch {
            visual.animateTo(profiles[target], settleDrag = target != HomeHandleState.PRESSED)
            if (target == HomeHandleState.HOME && policy.homeAnimationFinished(epoch, SystemClock.uptimeMillis())) {
                // Start the hold AFTER all three animation channels finish, even at 3000 ms.
                val deadline = checkNotNull(policy.resetAtMillis)
                // Recheck the monotonic deadline in case a scheduler resumes slightly early.
                while (policy.generation == epoch) {
                    val now = SystemClock.uptimeMillis()
                    if (now < deadline) {
                        delay(deadline - now)
                    } else {
                        if (policy.resetIfDue(epoch, now)) {
                            phase = HomeHandleState.NORMAL
                            visual.animateTo(profiles.normal, settleDrag = true)
                        }
                        break
                    }
                }
            }
        }
    }
}

private val PreviewPositionEasing = CubicBezierEasing(
    HandleAnimationPolicy.POSITION_X1, HandleAnimationPolicy.POSITION_Y1,
    HandleAnimationPolicy.POSITION_X2, HandleAnimationPolicy.POSITION_Y2,
)
private val PreviewAlphaEasing = Easing(HandleAnimationPolicy::alphaFraction)

internal class PreviewVisual(settings: HomeHandleSettings) {
    var alpha by mutableFloatStateOf(1f - settings.transDegree / 100f)
    var scaleX by mutableFloatStateOf(settings.scaleX)
    var scaleY by mutableFloatStateOf(settings.scaleY)
    var offsetX by mutableFloatStateOf(settings.offsetX)
    var offsetY by mutableFloatStateOf(settings.offsetY)
    var dragOffset by mutableFloatStateOf(0f)

    fun snapTo(settings: HomeHandleSettings) {
        alpha = 1f - settings.transDegree / 100f
        scaleX = settings.scaleX
        scaleY = settings.scaleY
        offsetX = settings.offsetX
        offsetY = settings.offsetY
        dragOffset = 0f
    }

    suspend fun animateTo(settings: HomeHandleSettings, settleDrag: Boolean) = coroutineScope {
        val fromScaleX = scaleX
        val fromScaleY = scaleY
        val fromX = offsetX
        val fromY = offsetY
        val fromDrag = dragOffset
        launch {
            animate(alpha, 1f - settings.transDegree / 100f, animationSpec = tween(previewDuration(settings.alphaAnimDuration), easing = PreviewAlphaEasing)) { value, _ ->
                alpha = value
            }
        }
        launch {
            animate(0f, 1f, animationSpec = tween(previewDuration(settings.scaleAnimDuration), easing = PreviewPositionEasing)) { fraction, _ ->
                scaleX = fromScaleX + (settings.scaleX - fromScaleX) * fraction
                scaleY = fromScaleY + (settings.scaleY - fromScaleY) * fraction
            }
        }
        launch {
            animate(0f, 1f, animationSpec = tween(previewDuration(settings.xyAnimDuration), easing = PreviewPositionEasing)) { fraction, _ ->
                offsetX = fromX + (settings.offsetX - fromX) * fraction
                offsetY = fromY + (settings.offsetY - fromY) * fraction
                if (settleDrag) dragOffset = fromDrag * (1f - fraction)
            }
        }
    }
}

private class PreviewDragMotion {
    var offset by mutableFloatStateOf(0f)
    var returnJob: Job? = null
}
