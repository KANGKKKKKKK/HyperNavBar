package io.github.NotWayOut.MIUINavBar.hook

import android.animation.ValueAnimator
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
import java.lang.reflect.Field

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

    @Volatile private var settingsDirty = true
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        settingsDirty = true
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
    private var loggedInputError = false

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
    private var mLightColor = -1
    private var mDarkColor = -1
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
    private val systemHidden = BooleanArray(3)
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
        // This handler owns only this hook's work. Copied input events use a separate handler.
        mHandler.removeCallbacksAndMessages(null)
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
    }

    private fun hookSystemVisibility() {
        listOf("setAlpha", "setScaleX", "setScaleY").forEachIndexed { index, name ->
            module.hook(View::class.java.getDeclaredMethod(name, java.lang.Float.TYPE)).install { chain ->
                val result = chain.proceed()
                if (handleReady && chain.thisObject === mHomeHandle && !writingVisuals) {
                    val wasHidden = systemHidden[index]
                    systemHidden[index] = (chain.getArg(0) as Float) <= 0f
                    if (systemHidden[index]) {
                        safely {
                            if (this::alphaAnimator.isInitialized) {
                                alphaAnimator.removeAllListeners()
                                alphaAnimator.removeAllUpdateListeners()
                                alphaAnimator.cancel()
                            }
                            if (this::zoomXAnimator.isInitialized) zoomXAnimator.cancel()
                            if (this::zoomYAnimator.isInitialized) zoomYAnimator.cancel()
                            drag.reset()
                        }
                    } else if (wasHidden) {
                        onMain { animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL) }
                    }
                }
                result
            }
        }
    }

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
            zoomXAnimator.interpolator = PathInterpolator(0.39f, 1.58f, 0.44f, 1.07f)
            zoomYAnimator.interpolator = PathInterpolator(0.39f, 1.58f, 0.44f, 1.07f)

            zoomXAnimator.addUpdateListener {
                safely { writeVisuals { mHomeHandle.scaleX = it.animatedValue as Float } }
            }
            zoomYAnimator.addUpdateListener {
                safely { writeVisuals { mHomeHandle.scaleY = it.animatedValue as Float } }
            }
        }

        mHomeHandle.pivotX = (mHomeHandle.width / 2).toFloat()
        if (zoomXAnimator.isRunning) zoomXAnimator.cancel()
        if (zoomYAnimator.isRunning) zoomYAnimator.cancel()

        zoomXAnimator.setFloatValues(mHomeHandle.scaleX, scaleX)
        zoomYAnimator.setFloatValues(mHomeHandle.scaleY, scaleY)
        zoomXAnimator.duration = HookPolicy.duration(duration)
        zoomYAnimator.duration = HookPolicy.duration(duration)

        zoomXAnimator.start()
        zoomYAnimator.start()
    }

    private fun animateHomeHandleX(duration: Long, offset: Float) {
        if (!this::xAnimator.isInitialized) {
            xAnimator = ValueAnimator().apply {
                interpolator = PathInterpolator(0.39f, 1.58f, 0.44f, 1.07f)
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
        xAnimator.duration = HookPolicy.duration(duration)
        xAnimator.setFloatValues(baseTranslationX, offset)
        xAnimator.start()
    }

    private fun animateHomeHandleY(duration: Long, offset: Float) {
        if (!this::yAnimator.isInitialized) {
            yAnimator = ValueAnimator()
            yAnimator.interpolator = PathInterpolator(0.39f, 1.58f, 0.44f, 1.07f)

            yAnimator.addUpdateListener {
                safely { mHomeHandle.translationY = it.animatedValue as Float }
            }
        }

        yAnimator.cancel()
        yAnimator.duration = HookPolicy.duration(duration)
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
        val duration = HookPolicy.duration(setting.alphaAnimDuration,
            type == HomeHandleState.NORMAL && mHomeHandle.alpha != 0f)
        if (!this::alphaAnimator.isInitialized) alphaAnimator = ValueAnimator()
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
            writeVisuals { mHomeHandle.alpha = 1f }
        }
        effectiveBlur = blur
        if (mDarkColor != -1 && mLightColor != -1) {
            mDarkColor = Color.argb(if (blur) 0x55 else 0xee, Color.red(mDarkColor), Color.green(mDarkColor), Color.blue(mDarkColor))
            mLightColor = Color.argb(if (blur) 0x77 else 0xdd, Color.red(mLightColor), Color.green(mLightColor), Color.blue(mLightColor))
        }
        val targetAlpha = 1 - setting.transDegree.toFloat() / 100
        val from = if (blur) currBlurRadius.toFloat() / 10 else mHomeHandle.alpha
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
                                writeVisuals { handle.alpha = targetAlpha }
                            }
                        }
                        lastBlurRadius = currBlurRadius
                    } else {
                        // A radius animator that failed must never write its radius into alpha.
                        writeVisuals { handle.alpha = if (blur) targetAlpha else value }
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
        // System hiding cancels module alpha/scale animations, so positive actual values
        // while latched indicate an external restore that bypassed the public setters.
        systemHidden[0] = HookPolicy.reconcileSystemHidden(systemHidden[0], mHomeHandle.alpha)
        systemHidden[1] = HookPolicy.reconcileSystemHidden(systemHidden[1], mHomeHandle.scaleX)
        systemHidden[2] = HookPolicy.reconcileSystemHidden(systemHidden[2], mHomeHandle.scaleY)
    }

    private fun animateStateWhenIdle(state: HomeHandleState) {
        // The launcher may change while a quick-switch gesture is still in progress.
        if (!handleReady) return
        reconcileSystemHidden()
        if (drag.isActive || systemHidden.any { it }) return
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
            if (!loggedInputError) {
                loggedInputError = true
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
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                finishPress()
                reconcileSystemHidden()
                if (!HookPolicy.canPress(handle.isAttachedToWindow, handle.isShown,
                        handle.windowVisibility == View.VISIBLE, systemHidden.any { it }, parentsVisible(handle))) return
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

    private fun onUserPresent() {
        if (topActivityObserver == null) return

        val currentTopActivity = topActivityObserver!!.getObjectFieldCompat("mTopActivity") as? ComponentName

        mIsInHome = currentTopActivity?.packageName == "com.miui.home"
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
                if ("home_handle" == extractButton(str)) {
                    mHomeHandleId = (result as View).id
                }
                result
            }
        }

        module.hook(clazz.getDeclaredConstructor(Context::class.java, android.util.AttributeSet::class.java))
            .install { chain ->
                chain.proceed()
                val context = chain.getArg(0) as Context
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

                    // Only one configuration/launcher receiver is needed for the process.
                    if (receiverRegistered) return@onMain
                    val eventListener = object : BroadcastReceiver() {
                        override fun onReceive(context: Context?, intent: Intent?) {
                            onMain {
                                when (intent?.action) {
                                    Intent.ACTION_USER_PRESENT -> onUserPresent()
                                    "chen.action.home.blur.state.switched" ->
                                        onHomeBlurChanged(intent.getBooleanExtra("active", false))

                                    ACTION_CONFIG_CHANGED -> {
                                        settingsDirty = true
                                        animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
                                    }
                                }
                            }
                        }
                    }

                    val eventFilter = IntentFilter("chen.action.home.blur.state.switched")
                    eventFilter.addAction(Intent.ACTION_USER_PRESENT)
                    eventFilter.addAction(ACTION_CONFIG_CHANGED)
                    mContext!!.registerReceiver(eventListener, eventFilter)
                    receiverRegistered = true
                }
                null
            }

        module.hook(clazz.getDeclaredMethod("inflateLayout", String::class.java)).install { chain ->
            val result = chain.proceed()
            val inflater = chain.thisObject
            onMain {
                val oldHandle = if (this::mHomeHandle.isInitialized) mHomeHandle else null
                cancelHandleWork()
                val mHorizontal = inflater.getObjectFieldCompat("mHorizontal") as FrameLayout
                if (isAboveU && mHomeHandleId == -1) {
                    val context = mHorizontal.context
                    mHomeHandleId = context.resources.getIdentifier("home_handle", "id", context.packageName)
                }
                val handle = if (inflater.getIntFieldCompat("mNavBarMode") == 2) {
                    mHorizontal.findViewById<View>(mHomeHandleId)
                } else null
                if (handle != null) {
                    mHomeHandle = handle
                    if (handle !== oldHandle) {
                        systemHidden[0] = handle.alpha <= 0f
                        systemHidden[1] = handle.scaleX <= 0f
                        systemHidden[2] = handle.scaleY <= 0f
                    }
                    handleReady = true
                    baseTranslationX = handle.translationX
                    updateSettings(true)
                    val epoch = generation
                    mHandler.post {
                        safely {
                            if (epoch == generation && mHomeHandle === handle) {
                                animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
                            }
                        }
                    }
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

                if (chain.thisObject.getIntFieldCompat("mNavBarMode") != 2) {
                    if (origBarHeight > 0) {
                        result.height = origBarHeight
                    }
                    return@install result
                }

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
                    mIsInHome = currentTopActivity?.packageName == "com.miui.home"
                    animateStateWhenIdle(if (mIsInHome) HomeHandleState.HOME else HomeHandleState.NORMAL)
                    val context = observer.getObjectFieldCompat("mContext") as? Context
                    context?.sendBroadcast(Intent("chen.action.top_activity.switched").apply {
                        `package` = "com.miui.home"
                        putExtra("isEnteredHome", mIsInHome)
                    })
                }
            }
            result
        }
    }

    private fun hookNavigationHandle() {
        val clazz = Class.forName(NAVIGATION_HANDLE, false, classLoader)
        module.hook(clazz.getDeclaredMethod("setDarkIntensity", java.lang.Float.TYPE))
            .install { chain ->
                if (mDarkColor == -1) {
                    mDarkColor = chain.thisObject.getIntFieldCompat("mDarkColor")
                    mLightColor = chain.thisObject.getIntFieldCompat("mLightColor")
                } else {
                    chain.thisObject.setIntFieldCompat("mDarkColor", mDarkColor)
                    chain.thisObject.setIntFieldCompat("mLightColor", mLightColor)
                }
                chain.proceed()
            }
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
            if (statusBarCls.isInstance(chain.thisObject)) {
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
