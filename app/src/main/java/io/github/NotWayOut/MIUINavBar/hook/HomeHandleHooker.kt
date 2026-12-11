package io.github.NotWayOut.MIUINavBar.hook

import android.animation.ValueAnimator
import io.github.NotWayOut.MIUINavBar.animation.HandleAnimationPolicy
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.NotWayOut.MIUINavBar.config.readConfigBoolean
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.NotWayOut.MIUINavBar.BuildConfig
import io.github.NotWayOut.MIUINavBar.MainHook
import io.github.NotWayOut.MIUINavBar.config.ACTION_CONFIG_CHANGED
import io.github.NotWayOut.MIUINavBar.config.HomeHandleSettings
import io.github.NotWayOut.MIUINavBar.config.HomeHandleState
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_ANIM
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_BLUR_EFFECT
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_DISABLE_MOVE_EVENT
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_FORCE_ALPHA_AT_HOME
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_NO_SPACE
import io.github.NotWayOut.MIUINavBar.gesture.HorizontalHandleDrag
import io.github.NotWayOut.MIUINavBar.hook.MiBlurCompatUtils.isSupportMiBlur
import io.github.NotWayOut.MIUINavBar.hook.MiBlurCompatUtils.setMiBackgroundBlurModeCompat
import io.github.NotWayOut.MIUINavBar.hook.MiBlurCompatUtils.setMiBackgroundBlurRadius
import io.github.NotWayOut.MIUINavBar.hook.MiBlurCompatUtils.setMiViewBlurMode
import io.github.NotWayOut.MIUINavBar.hook.MiBlurCompatUtils.setPassWindowBlurEnabledCompat
import android.content.pm.PackageManager
import java.lang.reflect.Field
import java.util.WeakHashMap

/**
 * 小白条（手势线）动画 Hook。
 *
 * 迁移自 MIUI-Extra-YukiAPI 的 HomeHandleAnimatorHooker，改为 libxposed API 101 原生写法：
 * hook(executable).install { chain -> ... }，不再使用 YukiHookAPI 与 XposedHelpers。
 *
 * 跟手位移参考 Art-Chen 的普通模式，不改变导航栏窗口高度或触摸区域。
 */
class HomeHandleHooker(
    private val module: XposedModule,
    private val classLoader: ClassLoader,
    private val prefs: SharedPreferences,
) {

    private companion object {
        const val NAVIGATION_BAR_INFLATER_VIEW = "com.android.systemui.navigationbar.NavigationBarInflaterView"
        const val NAVIGATION_BAR = "com.android.systemui.navigationbar.NavigationBar"
        const val NAVIGATION_HANDLE = "com.android.systemui.navigationbar.gestural.NavigationHandle"
        const val MIUI_ACTIVITY_UTIL = "com.miui.systemui.util.MiuiActivityUtil"
        const val MIUI_TOP_ACTIVITY_OBSERVER = "com.miui.systemui.functions.MiuiTopActivityObserver"
        const val BAR_TRANSITIONS = "com.android.systemui.statusbar.phone.BarTransitions"
        const val PHONE_STATUS_BAR_TRANSITIONS = "com.android.systemui.statusbar.phone.PhoneStatusBarTransitions"
    }

    private val isAboveU = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    /** Lazily resolved default launcher package; never hardcoded. */
    private var launcherPackageName: String? = null

    @Volatile private var settingsDirty = true
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        settingsDirty = true
        onMain { requestConfigRefresh() }
    }

    private var prefsHasFileChanged: java.lang.reflect.Method? = null
    private var prefsReloadMethod: java.lang.reflect.Method? = null
    private var prefsReflectResolved = false
    private var lastPrefsCheckElapsed = 0L

    private var mContext: Context? = null
    private val mHandler = Handler(Looper.getMainLooper())
    private val inputHandler = Handler(Looper.getMainLooper())
    private var inputListenerRegistered = false
    private var receiverRegistered = false
    private var userPresentReceiverRegistered = false
    private val handleWorkToken = Any()
    private var primaryGestural = false
    private var loggedInputError = false
    private var lastInputErrorElapsed = 0L
    // getDisplayId is a hidden InputEvent API; resolve it once, not through the SDK stub.
    private val inputDisplayMethod = runCatching { InputEvent::class.java.getMethod("getDisplayId") }.getOrNull()

    private lateinit var mHomeHandle: View

    private var mHomeHandleId = -1
    private val navigationBarHeights = IntArray(4)
    private val realDisplaySize = Point()
    private var origBarHeight = 0
    private var handleReady = false
    private var movementDisabled = false
    private var baseTranslationX = 0f
    private val drag = HorizontalHandleDrag()
    private var debugDragDirections = 0
    private var useMiBlur = false
    private data class HandleColors(val dark: Int, val light: Int, var intensity: Float)
    private val handleColors = WeakHashMap<View, HandleColors>()
    private val tintedHandleColors = WeakHashMap<View, HandleColors>()
    private val handleIntensityCache = HandleIntensityCache()
    private var orientation = 0
    private var forceAlphaAtHome = false
    private var noSpace = false

    private var topActivityObserver: Any? = null

    private var mIsInHome = false

    private lateinit var normalSettings: HomeHandleSettings
    private lateinit var pressedSettings: HomeHandleSettings
    private lateinit var onHomeSettings: HomeHandleSettings

    private lateinit var zoomXAnimator: ValueAnimator
    private lateinit var zoomYAnimator: ValueAnimator
    private lateinit var xAnimator: ValueAnimator
    private lateinit var yAnimator: ValueAnimator
    private lateinit var alphaAnimator: ValueAnimator

    private var currBlurRadius = 0
    private var lastBlurRadius = 0

    private var effectiveBlur = false
    private var launcherBlurActive = false
    @Volatile private var generation = 0
    private var writingVisuals = false
    private val visuals = HandleVisualState()
    private val installedHooks = mutableListOf<XposedInterface.HookHandle>()

    private fun XposedInterface.HookBuilder.install(hooker: XposedInterface.Hooker) {
        installedHooks += intercept(hooker)
    }

    private fun installFeature(name: String, block: () -> Unit): Boolean {
        val start = installedHooks.size
        return try {
            block()
            true
        } catch (error: Throwable) {
            installedHooks.subList(start, installedHooks.size).toList().asReversed().forEach {
                runCatching { it.unhook() }.onFailure { failure ->
                    module.log(Log.ERROR, MainHook.TAG, "Failed to roll back $name hook", failure)
                }
            }
            installedHooks.subList(start, installedHooks.size).clear()
            module.log(Log.ERROR, MainHook.TAG, "Disabled hook feature: $name", error)
            false
        }
    }

    private fun safely(block: () -> Unit) {
        try { block() } catch (error: Throwable) {
            module.log(Log.WARN, MainHook.TAG, "Home handle callback failed", error)
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == mHandler.looper) safely(block)
        else mHandler.post { safely(block) }
    }

    private fun writeVisuals(block: () -> Unit) {
        val previous = writingVisuals
        writingVisuals = true
        try { block() } finally { writingVisuals = previous }
    }

    private fun cancelHandleWork() {
        generation++
        handleReady = false
        drag.reset()
        // Only view-generation work is disposable. Top-activity/config notifications must survive.
        mHandler.removeCallbacksAndMessages(handleWorkToken)
        if (this::alphaAnimator.isInitialized) {
            alphaAnimator.removeAllListeners()
            alphaAnimator.removeAllUpdateListeners()
            alphaAnimator.cancel()
        }
        if (this::zoomXAnimator.isInitialized) zoomXAnimator.cancel()
        if (this::zoomYAnimator.isInitialized) zoomYAnimator.cancel()
        if (this::xAnimator.isInitialized) xAnimator.cancel()
        if (this::yAnimator.isInitialized) yAnimator.cancel()
        effectiveBlur = false
        currBlurRadius = 0
        lastBlurRadius = 0
    }

    fun hook() {
        MiBlurCompatUtils.classLoader = classLoader
        // Core is transactional; optional ROM integrations fail independently.
        if (!installFeature("navigation core") {
                hookSystemVisibility()
                hookNavigationBarInflaterView()
                hookNavigationBar()
            }) error("Navigation core hooks were rolled back")
        runCatching { prefs.registerOnSharedPreferenceChangeListener(prefsListener) }
        installFeature("top activity") { hookTopActivityChanged() }
        installFeature("handle colors") { hookNavigationHandle() }
        installFeature("bar transitions") { hookBarTransitions() }
        installFeature("module disable restore") { hookModuleDisabledRestore() }
    }

    /** Restore original NavigationHandle colors when the master switch flips to disabled. */
    private fun hookModuleDisabledRestore() {
        // Any remote-preferences write is a candidate master-switch flip; re-reading the store
        // after proceed() keeps the decision out of argument guessing and works across frameworks.
        val prefsClass = prefs.javaClass
        val writeMethods = prefsClass.methods.filter { method ->
            method.name in setOf("putBoolean", "putInt", "putString", "putFloat", "putLong", "putStringSet")
        }
        if (writeMethods.isEmpty()) {
            module.log(Log.WARN, MainHook.TAG, "Master-switch color restore unavailable: no prefs write methods")
            return
        }
        for (method in writeMethods) {
            module.hook(method).install { chain ->
                val result = chain.proceed()
                val key = chain.getArg(0) as? String
                if (key == KEY_HOME_HANDLE_ANIM && readConfigBoolean(prefs, KEY_HOME_HANDLE_ANIM) == false) {
                    val view = if (this::mHomeHandle.isInitialized) mHomeHandle else null
                    restoreHandleColorsIfTinted(view)
                }
                result
            }
        }
    }

    /**
     * When the user turns the handle feature off while SystemUI keeps running, any tinted
     * mDarkColor/mLightColor we wrote would persist until the next SystemUI restart. The
     * remote-preferences change listener restores captured original colors when the master
     * switch flips to disabled, so the handle returns to ROM defaults immediately.
     */
    private fun restoreHandleColorsIfTinted(view: View?) {
        if (view == null) return
        val original = handleColors[view] ?: return
        if (tintedHandleColors[view] == null) return
        runCatching {
            view.setIntFieldCompat("mDarkColor", original.dark)
            view.setIntFieldCompat("mLightColor", original.light)
            handleIntensityCache.invalidate(view)
            findMethodCompat(view.javaClass, "setDarkIntensity", java.lang.Float.TYPE)
                .invoke(view, original.intensity)
        }
        tintedHandleColors.remove(view)
    }

    private fun hookSystemVisibility() {
        listOf("setAlpha", "setScaleX", "setScaleY").forEachIndexed { index, name ->
            module.hook(View::class.java.getDeclaredMethod(name, java.lang.Float.TYPE)).install { chain ->
                if (!handleReady || chain.thisObject !== mHomeHandle || writingVisuals) return@install chain.proceed()
                val wasHidden = visuals.hidden
                // Compose every external animation frame with the module's independent value.
                // A system fade ending at 1 must not overwrite a configured alpha of 0 or 0.4.
                val value = visuals.setSystem(index, chain.getArg(0) as Float)
                val result = chain.proceed(arrayOf(value))
                if (visuals.hidden) {
                    safely {
                        if (this::alphaAnimator.isInitialized) {
                            alphaAnimator.removeAllListeners()
                            alphaAnimator.removeAllUpdateListeners()
                            alphaAnimator.cancel()
                        }
                        if (this::zoomXAnimator.isInitialized) zoomXAnimator.cancel()
                        if (this::zoomYAnimator.isInitialized) zoomYAnimator.cancel()
                        if (this::xAnimator.isInitialized) xAnimator.cancel()
                        if (this::yAnimator.isInitialized) yAnimator.cancel()
                        drag.reset()
                    }
                } else if (wasHidden) {
                    onMain { animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL) }
                }
                result
            }
        }
    }

    private fun setModuleVisual(axis: Int, value: Float) = writeVisuals {
        val combined = visuals.setModule(axis, value)
        when (axis) {
            0 -> mHomeHandle.alpha = combined
            1 -> mHomeHandle.scaleX = combined
            2 -> mHomeHandle.scaleY = combined
        }
    }

    private fun positionInterpolator() = PathInterpolator(
        HandleAnimationPolicy.POSITION_X1, HandleAnimationPolicy.POSITION_Y1,
        HandleAnimationPolicy.POSITION_X2, HandleAnimationPolicy.POSITION_Y2,
    )

    private fun isPrimaryDisplay(context: Context): Boolean = runCatching {
        HookPolicy.supportsDisplay(context.display?.displayId)
    }.getOrDefault(false)

    private fun isPrimaryNavigationBar(bar: Any): Boolean = runCatching {
        isPrimaryDisplay(bar.getObjectFieldCompat("mContext") as Context)
    }.getOrDefault(false)

    /* ---------------------------------- 配置读取 ---------------------------------- */

    private fun updateSettings(force: Boolean = false) {
        refreshPrefsIfChanged()
        if (force || settingsDirty) {
            settingsDirty = false
            normalSettings = HomeHandleSettings.from(prefs, HomeHandleState.NORMAL)
            pressedSettings = HomeHandleSettings.from(prefs, HomeHandleState.PRESSED)
            onHomeSettings = HomeHandleSettings.from(prefs, HomeHandleState.HOME)

            useMiBlur = readConfigBoolean(prefs, KEY_HOME_HANDLE_BLUR_EFFECT)
            forceAlphaAtHome = readConfigBoolean(prefs, KEY_HOME_HANDLE_FORCE_ALPHA_AT_HOME)
            noSpace = readConfigBoolean(prefs, KEY_HOME_HANDLE_NO_SPACE)
            movementDisabled = readConfigBoolean(prefs, KEY_HOME_HANDLE_DISABLE_MOVE_EVENT)
        }
    }

    /**
     * 热更新配置的兜底路径。
     *
     * 正常情况下配置变更由设置页广播（[ACTION_CONFIG_CHANGED]）触发，几乎零开销；
     * 这里仅以低频（2 秒）检查文件变化，兼容广播未能送达的框架，避免每次触摸都做文件 stat。
     */
    private fun refreshPrefsIfChanged() {
        if (settingsDirty) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastPrefsCheckElapsed < 2000L) return
        lastPrefsCheckElapsed = now

        if (!prefsReflectResolved) {
            prefsReflectResolved = true
            prefsHasFileChanged = runCatching {
                prefs.javaClass.getMethod("hasFileChanged")
            }.getOrNull()
            prefsReloadMethod = runCatching {
                prefs.javaClass.getMethod("reload")
            }.getOrNull()
        }

        val hasFileChanged = prefsHasFileChanged ?: return
        val changed = runCatching {
            hasFileChanged.invoke(prefs) as? Boolean
        }.getOrNull() ?: return

        if (changed) {
            runCatching { prefsReloadMethod?.invoke(prefs) }
            settingsDirty = true
        }
    }

    /* ----------------------------------- 动画 ----------------------------------- */

    private fun animateZoomTo(scaleX: Float, scaleY: Float, duration: Long) {
        if (!this::zoomXAnimator.isInitialized) {
            zoomXAnimator = ValueAnimator()
            zoomYAnimator = ValueAnimator()
            zoomXAnimator.interpolator = positionInterpolator()
            zoomYAnimator.interpolator = positionInterpolator()

            zoomXAnimator.addUpdateListener {
                safely { setModuleVisual(1, it.animatedValue as Float) }
            }
            zoomYAnimator.addUpdateListener {
                safely { setModuleVisual(2, it.animatedValue as Float) }
            }
        }

        mHomeHandle.pivotX = (mHomeHandle.width / 2).toFloat()
        if (zoomXAnimator.isRunning) zoomXAnimator.cancel()
        if (zoomYAnimator.isRunning) zoomYAnimator.cancel()

        zoomXAnimator.setFloatValues(visuals.moduleValue(1), scaleX)
        zoomYAnimator.setFloatValues(visuals.moduleValue(2), scaleY)
        zoomXAnimator.duration = HandleAnimationPolicy.duration(duration)
        zoomYAnimator.duration = HandleAnimationPolicy.duration(duration)

        zoomXAnimator.start()
        zoomYAnimator.start()
    }

    private fun animateHomeHandleX(duration: Long, offset: Float) {
        if (!this::xAnimator.isInitialized) {
            xAnimator = ValueAnimator().apply {
                interpolator = positionInterpolator()
                addUpdateListener {
                    safely {
                        baseTranslationX = it.animatedValue as Float
                        mHomeHandle.translationX = baseTranslationX + drag.offsetX
                    }
                }
            }
        }
        xAnimator.cancel()
        // After release, offsetX is zero but the View is still at the last drawn position.
        baseTranslationX = mHomeHandle.translationX - drag.offsetX
        xAnimator.duration = HandleAnimationPolicy.duration(duration)
        xAnimator.setFloatValues(baseTranslationX, offset)
        xAnimator.start()
    }

    private fun animateHomeHandleY(duration: Long, offset: Float) {
        if (!this::yAnimator.isInitialized) {
            yAnimator = ValueAnimator()
            yAnimator.interpolator = positionInterpolator()

            yAnimator.addUpdateListener {
                safely { mHomeHandle.translationY = it.animatedValue as Float }
            }
        }

        yAnimator.cancel()
        yAnimator.duration = HandleAnimationPolicy.duration(duration)
        yAnimator.setFloatValues(mHomeHandle.translationY, offset)

        yAnimator.start()
    }

    private fun animateHomeHandleXYToNormal(type: HomeHandleState) {
        val setting = when (type) {
            HomeHandleState.NORMAL -> normalSettings
            HomeHandleState.HOME -> onHomeSettings
            HomeHandleState.PRESSED -> pressedSettings
        }
        animateHomeHandleX(setting.xyAnimDuration, setting.offsetX)
        animateHomeHandleY(setting.xyAnimDuration, setting.offsetY)
    }

    private fun opacityHomeHandle(type: HomeHandleState) {
        if (!handleReady) return
        updateSettings()
        val setting = when (type) {
            HomeHandleState.HOME -> onHomeSettings
            HomeHandleState.NORMAL -> normalSettings
            HomeHandleState.PRESSED -> pressedSettings
        }
        val duration = HandleAnimationPolicy.duration(setting.alphaAnimDuration)
        if (!this::alphaAnimator.isInitialized) alphaAnimator = ValueAnimator().apply {
            interpolator = android.animation.TimeInterpolator(HandleAnimationPolicy::alphaFraction)
        }
        // Cancellation must not invoke stale end callbacks; update listeners are a separate list.
        alphaAnimator.removeAllListeners()
        alphaAnimator.removeAllUpdateListeners()
        alphaAnimator.cancel()
        var blur = HookPolicy.useBlur(useMiBlur,
            runCatching { mHomeHandle.isSupportMiBlur() }.getOrDefault(false),
            orientation, forceAlphaAtHome && type == HomeHandleState.HOME, launcherBlurActive)
        if (blur) {
            blur = runCatching {
                mHomeHandle.setMiBackgroundBlurModeCompat(1)
                mHomeHandle.setMiBackgroundBlurRadius(currBlurRadius)
                mHomeHandle.setMiViewBlurMode(2)
                mHomeHandle.setPassWindowBlurEnabledCompat(true)
            }.isSuccess
        }
        if (!blur) {
            // Best effort cleanup also runs when advanced materials were turned off mid-animation.
            runCatching { mHomeHandle.setMiBackgroundBlurRadius(0) }
            runCatching { mHomeHandle.setMiBackgroundBlurModeCompat(0) }
            runCatching { mHomeHandle.setMiViewBlurMode(0) }
            runCatching { mHomeHandle.setPassWindowBlurEnabledCompat(false) }
            currBlurRadius = 0
            lastBlurRadius = 0
        } else {
            setModuleVisual(0, 1f)
        }
        effectiveBlur = blur
        refreshHandleColors()
        val targetAlpha = 1 - setting.transDegree.toFloat() / 100
        val from = if (blur) currBlurRadius.toFloat() / 10 else visuals.moduleValue(0)
        val to = if (blur) setting.transDegree.toFloat() / 10 else targetAlpha
        val handle = mHomeHandle
        val epoch = generation
        alphaAnimator.addUpdateListener { animator ->
            safely {
                if (epoch == generation && handleReady && handle === mHomeHandle) {
                    val value = animator.animatedValue as Float
                    if (effectiveBlur) {
                        currBlurRadius = value.toInt() * 10
                        if (currBlurRadius != lastBlurRadius) {
                            val applied = runCatching { handle.setMiBackgroundBlurRadius(currBlurRadius) }.isSuccess
                            if (!applied) {
                                effectiveBlur = false
                                runCatching { handle.setMiBackgroundBlurModeCompat(0) }
                                runCatching { handle.setMiViewBlurMode(0) }
                                runCatching { handle.setPassWindowBlurEnabledCompat(false) }
                                setModuleVisual(0, targetAlpha)
                                refreshHandleColors()
                            }
                        }
                        lastBlurRadius = currBlurRadius
                    } else {
                        // A radius animator that failed must never write its radius into alpha.
                        setModuleVisual(0, if (blur) targetAlpha else value)
                    }
                }
            }
        }
        alphaAnimator.duration = duration
        alphaAnimator.setFloatValues(from, to)
        alphaAnimator.start()
        animateZoomTo(setting.scaleX, setting.scaleY, setting.scaleAnimDuration)
    }

    /** Main-thread reconciliation only; no extra global hooks for RenderNode animations. */
    private fun reconcileSystemHidden() {
        if (!handleReady) return
        val actual = floatArrayOf(mHomeHandle.alpha, mHomeHandle.scaleX, mHomeHandle.scaleY)
        actual.forEachIndexed { axis, value ->
            if (visuals.reconcile(axis, value)) setModuleVisual(axis, visuals.moduleValue(axis))
        }
    }

    private fun animateStateWhenIdle(state: HomeHandleState) {
        // The launcher may change while a quick-switch gesture is still in progress.
        if (!handleReady) return
        reconcileSystemHidden()
        if (drag.isActive || visuals.hidden) return
        opacityHomeHandle(state)
        animateHomeHandleXYToNormal(state)
    }

    private fun onHomeBlurChanged(active: Boolean) {
        launcherBlurActive = active
        animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
    }

    /* ---------------------------------- 输入事件 ---------------------------------- */

    private fun onInputEvent(inputEvent: InputEvent) {
        if (inputEvent !is MotionEvent || !inputEvent.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return
        when (inputEvent.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> Unit
            else -> return
        }
        // InputChannelCompat already delivers on the main looper. Only copy legacy off-thread events.
        if (Looper.myLooper() == mHandler.looper) {
            handleMotionEventSafely(inputEvent)
        } else {
            val copy = MotionEvent.obtainNoHistory(inputEvent)
            val epoch = generation
            if (!inputHandler.post {
                    try {
                        if (epoch == generation) handleMotionEventSafely(copy)
                    } finally {
                        copy.recycle()
                    }
                }) copy.recycle()
        }
    }

    private fun handleMotionEventSafely(event: MotionEvent) {
        try {
            handleMotionEvent(event)
        } catch (error: Exception) {
            drag.reset()
            // Rate-limit instead of a one-shot latch: new failure kinds stay visible.
            val now = SystemClock.elapsedRealtime()
            if (!loggedInputError || now - lastInputErrorElapsed >= 30_000L) {
                loggedInputError = true
                lastInputErrorElapsed = now
                module.log(Log.WARN, MainHook.TAG, "Home handle gesture update failed", error)
            }
        }
    }

    private fun parentsVisible(handle: View): Boolean {
        var parent = handle.parent
        while (parent is View) {
            if (parent.alpha <= 0f || parent.scaleX <= 0f || parent.scaleY <= 0f) return false
            parent = parent.parent
        }
        return true
    }

    private fun handleMotionEvent(event: MotionEvent) {
        if (!handleReady) return
        val handle = mHomeHandle
        val eventDisplay = inputDisplayMethod?.invoke(event) as? Int
        if (!HookPolicy.supportsDisplay(eventDisplay) || handle.display?.displayId != eventDisplay) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                finishPress()
                reconcileSystemHidden()
                if (!HookPolicy.canPress(handle.isAttachedToWindow, handle.isShown,
                        handle.windowVisibility == View.VISIBLE, visuals.hidden, parentsVisible(handle))) return
                val display = handle.display ?: return
                @Suppress("DEPRECATION")
                display.getRealSize(realDisplaySize)
                val navHeight = navigationBarHeights.getOrNull(display.rotation)?.takeIf { it > 0 }
                    ?: origBarHeight.takeIf { it > 0 } ?: return
                val legacyHeight = if (!isAboveU) mContext?.let(::getScreenHeight) else null
                val top = if (legacyHeight != null && realDisplaySize.y - legacyHeight in 2..(navHeight * 2)) {
                    legacyHeight
                } else {
                    realDisplaySize.y - navHeight
                }
                val x = event.rawX
                val y = event.rawY
                if (x < 0f || x >= realDisplaySize.x || y < top || y >= realDisplaySize.y) return

                updateSettings()
                val limitPx = minOf(realDisplaySize.x * 0.2f, 96f * handle.resources.displayMetrics.density)
                drag.start(event.getPointerId(0), event.downTime, x, limitPx)
                if (drag.isActive) {
                    opacityHomeHandle(HomeHandleState.PRESSED)
                    animateHomeHandleXYToNormal(HomeHandleState.PRESSED)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val pointer = drag.activePointer(event.downTime)
                if (pointer < 0 || movementDisabled) return
                val index = event.findPointerIndex(pointer)
                if (index < 0 || !handle.isAttachedToWindow || !handle.isShown) {
                    finishPress()
                    return
                }
                val offset = drag.move(pointer, event.downTime, event.getRawX(index)) ?: return
                handle.translationX = baseTranslationX + offset
                if (BuildConfig.DEBUG && offset != 0f) {
                    val direction = if (offset < 0f) 1 else 2
                    if (debugDragDirections and direction == 0) {
                        debugDragDirections = debugDragDirections or direction
                        // No input coordinates or app details are logged.
                        module.log(Log.DEBUG, MainHook.TAG, "Horizontal follow applied: ${if (direction == 1) "left" else "right"}")
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (drag.belongsTo(event.downTime)) finishPress()
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (drag.activePointer(event.downTime) == event.getPointerId(event.actionIndex)) finishPress()
            }
        }
    }

    private fun finishPress() {
        if (!drag.isActive) return
        drag.reset()
        if (handleReady && mHomeHandle.isAttachedToWindow) {
            animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
        }
    }

    private fun currentLauncherPackage(context: Context?): String? {
        if (launcherPackageName != null) return launcherPackageName
        val ctx = context ?: mContext ?: return null
        launcherPackageName = runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            ctx.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
                ?.takeIf { it != "com.android.systemui" && "android" != it }
        }.getOrNull()
        return launcherPackageName
    }

    private fun onUserPresent() {
        if (topActivityObserver == null) return

        val currentTopActivity = topActivityObserver!!.getObjectFieldCompat("mTopActivity") as? ComponentName

        mIsInHome = currentTopActivity?.packageName != null &&
            currentTopActivity.packageName == currentLauncherPackage(null)
        animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
    }

    /* ----------------------------------- Hook ----------------------------------- */

    @SuppressLint("DiscouragedApi")
    private fun hookNavigationBarInflaterView() {
        val clazz = Class.forName(NAVIGATION_BAR_INFLATER_VIEW, false, classLoader)

        if (!isAboveU) {
            module.hook(
                clazz.getDeclaredMethod(
                    "createView",
                    String::class.java,
                    ViewGroup::class.java,
                    android.view.LayoutInflater::class.java
                )
            ).install { chain ->
                val result = chain.proceed()
                val str = chain.getArg(0) as String
                if ("home_handle" == extractButton(str) && result is View && isPrimaryDisplay(result.context)) {
                    mHomeHandleId = result.id
                }
                result
            }
        }

        module.hook(clazz.getDeclaredConstructor(Context::class.java, android.util.AttributeSet::class.java))
            .install { chain ->
                chain.proceed()
                val context = chain.getArg(0) as Context
                if (!isPrimaryDisplay(context)) return@install null
                onMain {
                    mContext = context
                    if (!inputListenerRegistered) {
                        runCatching {
                            ChenInputEventDispatcher.init(mContext!!, classLoader)
                        }.onFailure {
                            module.log(Log.ERROR, MainHook.TAG, "Failed to start home handle input monitor", it)
                        }
                        if (ChenInputEventDispatcher.isInited()) {
                            ChenInputEventDispatcher.registerInputEventListener(::onInputEvent)
                            inputListenerRegistered = true
                            module.log(Log.INFO, MainHook.TAG, "Home handle input monitor registered")
                        }
                    }
                    updateSettings(true)

                    registerReceivers(context)
                }
                null
            }

        module.hook(clazz.getDeclaredMethod("inflateLayout", String::class.java)).install { chain ->
            val result = chain.proceed()
            val inflater = chain.thisObject
            if (inflater !is View || !isPrimaryDisplay(inflater.context)) return@install result
            onMain {
                val oldHandle = if (this::mHomeHandle.isInitialized) mHomeHandle else null
                cancelHandleWork()
                val mHorizontal = inflater.getObjectFieldCompat("mHorizontal") as FrameLayout
                if (isAboveU && mHomeHandleId == -1) {
                    val context = mHorizontal.context
                    mHomeHandleId = context.resources.getIdentifier("home_handle", "id", context.packageName)
                }
                primaryGestural = inflater.getIntFieldCompat("mNavBarMode") == 2
                val handle = if (primaryGestural) {
                    mHorizontal.findViewById<View>(mHomeHandleId)
                } else null
                if (handle != null) {
                    mHomeHandle = handle
                    if (handle !== oldHandle) {
                        visuals.reset(handle.alpha, handle.scaleX, handle.scaleY)
                    }
                    handleReady = true
                    baseTranslationX = handle.translationX
                    updateSettings(true)
                    val epoch = generation
                    mHandler.postAtTime({
                        safely {
                            if (epoch == generation && handleReady && mHomeHandle === handle) {
                                animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
                            }
                        }
                    }, handleWorkToken, SystemClock.uptimeMillis())
                }
            }
            result
        }
    }

    private fun hookNavigationBar() {
        val clazz = Class.forName(NAVIGATION_BAR, false, classLoader)

        module.hook(clazz.getDeclaredMethod("getBarLayoutParamsForRotation", java.lang.Integer.TYPE))
            .install { chain ->
                val result = chain.proceed() as WindowManager.LayoutParams
                val orientationFor = chain.getArg(0) as Int

                if (!isPrimaryNavigationBar(chain.thisObject)) return@install result
                primaryGestural = chain.thisObject.getIntFieldCompat("mNavBarMode") == 2
                // Never replace the platform's dimensions for non-gesture navigation.
                if (!primaryGestural) return@install result

                if (orientationFor in navigationBarHeights.indices && result.height > 0) {
                    navigationBarHeights[orientationFor] = result.height
                    if (orientationFor == 0) origBarHeight = result.height
                }

                safely {
                    updateSettings()
                    if (!noSpace || orientationFor != 0) return@safely
                    lateinit var inset: Insets
                    lateinit var insets: Array<Insets>
                    lateinit var insetsProviderArr: Array<*>
                    lateinit var insetsProviderOverride: Any
                    if (!isAboveU) {
                        @Suppress("UNCHECKED_CAST")
                        insets = getFieldValue(result, "providedInternalInsets") as Array<Insets>
                        inset = insets[1]
                    } else {
                        // U 以上
                        insetsProviderArr = getFieldValue(result, "providedInsets") as Array<*>
                        insetsProviderOverride = insetsProviderArr[0]!!
                        inset = findMethodCompat(insetsProviderOverride.javaClass, "getInsetsSize")
                            .invoke(insetsProviderOverride) as Insets
                    }

                    updateSettings()
                    if (noSpace && orientationFor == 0) {
                        inset = if (isAboveU) {
                            Insets.of(inset.left, 0, inset.right, 0)
                        } else {
                            Insets.of(inset.left, result.height, inset.right, 0)
                        }
                    }

                    // 应用 Inset
                    if (!isAboveU) {
                        insets[1] = inset
                        setFieldValue(result, "providedInternalInsets", insets)
                    } else {
                        findMethodCompat(insetsProviderOverride.javaClass, "setInsetsSize", Insets::class.java)
                            .invoke(insetsProviderOverride, inset)
                        setFieldValue(result, "providedInsets", insetsProviderArr)
                    }
                }
                result
            }

        module.hook(clazz.getDeclaredMethod("repositionNavigationBar", java.lang.Integer.TYPE))
            .install { chain ->
                val newOrientation = chain.getArg(0) as Int
                val result = chain.proceed()
                if (!isPrimaryNavigationBar(chain.thisObject)) return@install result
                onMain {
                    if (newOrientation != orientation) {
                        orientation = newOrientation
                        finishPress()
                        animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
                    }
                }
                result
            }
    }

    private fun hookTopActivityChanged() {
        val activityChangedNotify = if (!isAboveU) {
            Class.forName(MIUI_ACTIVITY_UTIL, false, classLoader).getDeclaredMethod("notifyListeners")
        } else {
            // U 以上
            val clazz = Class.forName(MIUI_TOP_ACTIVITY_OBSERVER, false, classLoader)
            clazz.declaredMethods.first { it.name == "onTaskMovedToFront" && it.parameterCount == 1 }
        }

        var mLastTopActivity: ComponentName? = null
        var mLastInSmallWindow = false

        module.hook(activityChangedNotify).install { chain ->
            val result = chain.proceed()
            val observer = chain.thisObject
            // Binder callbacks may arrive off the UI thread; both state and view work are serialized.
            onMain {
                topActivityObserver = observer
                val currentTopActivity = observer.getObjectFieldCompat("mTopActivity") as? ComponentName
                val inSmallWindow = runCatching {
                    observer.getObjectFieldCompat("mInSmallWindow") as? Boolean == true
                }.getOrDefault(false)
                if (mLastInSmallWindow != inSmallWindow || mLastTopActivity != currentTopActivity) {
                    mLastInSmallWindow = inSmallWindow
                    mLastTopActivity = currentTopActivity
                    val context = observer.getObjectFieldCompat("mContext") as? Context
                    val launcher = currentLauncherPackage(context)
                    mIsInHome = currentTopActivity?.packageName != null &&
                        currentTopActivity.packageName == launcher
                    animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
                    // Legacy launcher interoperability broadcast: targeted only when the actual
                    // launcher is identified, so unknown or non-MIUI launchers receive nothing.
                    if (launcher != null) {
                        context?.sendBroadcast(Intent("chen.action.top_activity.switched").apply {
                            `package` = launcher
                            putExtra("isEnteredHome", mIsInHome)
                        })
                    }
                }
            }
            result
        }
    }

    private fun hookNavigationHandle() {
        val clazz = Class.forName(NAVIGATION_HANDLE, false, classLoader)
        module.hook(clazz.getDeclaredMethod("setDarkIntensity", java.lang.Float.TYPE))
            .install { chain ->
                val view = chain.thisObject as View
                if (isPrimaryDisplay(view.context)) {
                    val intensity = chain.getArg(0) as Float
                    val colors = handleColors.getOrPut(view) {
                        HandleColors(view.getIntFieldCompat("mDarkColor"), view.getIntFieldCompat("mLightColor"), intensity)
                    }
                    colors.intensity = intensity
                    if (handleReady && view === mHomeHandle) applyHandleColors(view, colors)
                }
                chain.proceed()
            }
    }

    private fun applyHandleColors(view: View, colors: HandleColors) {
        fun tint(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        val dark = tint(colors.dark, if (effectiveBlur) 0x55 else 0xee)
        val light = tint(colors.light, if (effectiveBlur) 0x77 else 0xdd)
        view.setIntFieldCompat("mDarkColor", dark)
        view.setIntFieldCompat("mLightColor", light)
        tintedHandleColors[view] = colors.copy(intensity = colors.intensity)
    }

    private fun restoreHandleColors(view: View) {
        val original = handleColors[view] ?: return
        view.setIntFieldCompat("mDarkColor", original.dark)
        view.setIntFieldCompat("mLightColor", original.light)
        handleIntensityCache.invalidate(view)
        tintedHandleColors.remove(view)
    }

    private fun refreshHandleColors() {
        if (!handleReady) return
        val colors = handleColors[mHomeHandle] ?: return
        safely {
            applyHandleColors(mHomeHandle, colors)
            // Some ROMs cache intensity; others repaint from their Paint and have no such field.
            // A missing or incompatible optional cache must never skip the actual color setter.
            handleIntensityCache.invalidate(mHomeHandle)
            findMethodCompat(mHomeHandle.javaClass, "setDarkIntensity", java.lang.Float.TYPE)
                .invoke(mHomeHandle, colors.intensity)
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // Explicit flags on 33+; legacy overload on 31/32.
    private fun registerReceivers(context: Context) {
        if (!userPresentReceiverRegistered) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_USER_PRESENT) onMain { onUserPresent() }
                }
            }
            safely {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(receiver, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED)
                } else context.registerReceiver(receiver, IntentFilter(Intent.ACTION_USER_PRESENT))
                userPresentReceiverRegistered = true
            }
        }
        if (receiverRegistered) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                onMain {
                    when (intent?.action) {
                        ACTION_CONFIG_CHANGED -> {
                            // The sender cannot provide configuration values: only the framework store is trusted.
                            settingsDirty = true
                            requestConfigRefresh()
                        }
                        "chen.action.home.blur.state.switched" -> {
                            // Legacy launcher interoperability: a visual hint only, not an authorization channel.
                            launcherBlurActive = intent.getBooleanExtra("active", false)
                            requestConfigRefresh()
                        }
                    }
                }
            }
        }
        val filter = IntentFilter(ACTION_CONFIG_CHANGED).apply {
            addAction("chen.action.home.blur.state.switched")
        }
        safely {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Both actions are untrusted triggers only: values always come from the
                // framework store, so a not-exported receiver still works when the settings
                // app or launcher targets the module package explicitly. Random apps can
                // no longer spray these actions system-wide.
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else context.registerReceiver(receiver, filter)
            receiverRegistered = true
        }
    }

    private val configRefresh = Runnable {
        safely { animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL) }
    }

    private fun requestConfigRefresh() {
        // Coalesce external invalidations without losing the latest state or starving refresh.
        if (!mHandler.hasCallbacks(configRefresh)) mHandler.postDelayed(configRefresh, 50L)
    }

    private fun hookBarTransitions() {
        updateSettings(true)
        if (!noSpace) return

        val statusBarCls = Class.forName(PHONE_STATUS_BAR_TRANSITIONS, false, classLoader)
        val barTransitionsCls = Class.forName(BAR_TRANSITIONS, false, classLoader)
        val applyModeBackground = barTransitionsCls.declaredMethods.first {
            it.name == "applyModeBackground" && it.parameterCount == 2
        }

        module.hook(applyModeBackground).install { chain ->
            // 忽略状态栏过渡
            val view = runCatching { chain.thisObject.getObjectFieldCompat("mView") as? View }.getOrNull()
            if (statusBarCls.isInstance(chain.thisObject) || !primaryGestural || orientation != 0 ||
                view == null || !isPrimaryDisplay(view.context)) {
                return@install chain.proceed()
            }

            val mode = chain.getArg(0) as Int
            if (mode in 1..4) {
                chain.proceed(arrayOf(0, chain.getArg(1)))
            } else {
                chain.proceed()
            }
        }
    }

    /* ---------------------------------- 反射辅助 ---------------------------------- */

    private fun findFieldCompat(clazz: Class<*>, name: String): Field {
        var c: Class<*>? = clazz
        while (c != null) {
            try {
                return c.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                c = c.superclass
            }
        }
        throw NoSuchFieldException("${clazz.name}#$name")
    }

    private fun findMethodCompat(clazz: Class<*>, name: String, vararg parameterTypes: Class<*>): java.lang.reflect.Method {
        var c: Class<*>? = clazz
        while (c != null) {
            try {
                return c.getDeclaredMethod(name, *parameterTypes).apply { isAccessible = true }
            } catch (_: NoSuchMethodException) {
                c = c.superclass
            }
        }
        throw NoSuchMethodException("${clazz.name}#$name")
    }

    private fun getFieldValue(obj: Any, name: String): Any? =
        findFieldCompat(obj.javaClass, name).get(obj)

    private fun setFieldValue(obj: Any, name: String, value: Any?) {
        findFieldCompat(obj.javaClass, name).set(obj, value)
    }

    private fun Any.getObjectFieldCompat(name: String): Any? = getFieldValue(this, name)

    private fun Any.getIntFieldCompat(name: String): Int =
        findFieldCompat(javaClass, name).getInt(this)

    private fun Any.setIntFieldCompat(name: String, value: Int) {
        findFieldCompat(javaClass, name).setInt(this, value)
    }

    /* ---------------------------------- 屏幕信息 ---------------------------------- */

    private fun getScreenHeight(context: Context): Int {
        return context.resources?.displayMetrics?.heightPixels ?: 0
    }

    private fun extractButton(str: String): String {
        return if (!str.contains("[")) str else str.substring(0, str.indexOf("["))
    }
}
