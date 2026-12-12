package io.github.NotWayOut.MIUINavBar.hook

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class HandleColorStateTest {
    private class FakeHandle(val originalDark: Int = 0xff123456.toInt(), val originalLight: Int = 0xffabcdef.toInt()) {
        var dark = originalDark
        var light = originalLight
        private var mDarkIntensity = Float.NaN
        var paintedDark = dark
        var paintedLight = light
        var paintedIntensity = Float.NaN
        var paints = 0
        var invalidates = 0
        var failWrite = false
        var failPaint = false
        var failInvalidate = false
        var beforeSet: (Float) -> Unit = {}

        fun setDarkIntensity(intensity: Float) {
            beforeSet(intensity) // Same re-entry order as the production hook, before proceed().
            if (mDarkIntensity == intensity) return
            if (failPaint) error("paint failed")
            mDarkIntensity = intensity
            paintedIntensity = intensity
            paintedDark = dark
            paintedLight = light
            paints++
        }
    }

    private class MainQueue {
        private val mainThread = Thread.currentThread()
        val pending = ConcurrentLinkedQueue<() -> Unit>()
        val isMain: Boolean get() = Thread.currentThread() === mainThread
        fun dispatch(block: () -> Unit) { if (isMain) block() else pending.add(block) }
        fun drain() {
            check(isMain)
            while (true) (pending.poll() ?: break)()
        }
        fun background(block: () -> Unit) {
            val worker = Executors.newSingleThreadExecutor()
            try { worker.submit(Runnable { block() }).get(5, TimeUnit.SECONDS) } finally { worker.shutdownNow() }
        }
    }

    private class Fixture {
        val main = MainQueue()
        var now = 0L
        var failRead = false
        val errors = mutableListOf<Throwable>()
        val cache = HandleIntensityCache()
        val state = HandleColorState<FakeHandle>(
            readColors = { if (failRead) error("read failed"); it.dark to it.light },
            writeColors = { view, dark, light ->
                view.dark = dark
                if (view.failWrite) error("light write failed")
                view.light = light
            },
            repaint = { view, intensity ->
                cache.invalidate(view)
                view.setDarkIntensity(intensity)
                if (view.failInvalidate) error("invalidate failed")
                view.invalidates++
            },
            onFailure = errors::add,
            elapsedMillis = { now },
        )
        init { state.setEnabled(true) }

        fun tint(view: FakeHandle, repaint: Boolean = false): Boolean = state.apply(view, repaint) {
            (it.dark and 0x00ffffff or (0x55 shl 24)) to (it.light and 0x00ffffff or (0x77 shl 24))
        }

        fun record(view: FakeHandle, intensity: Float): Boolean {
            var accepted = false
            state.onIntensity(view, intensity, main::dispatch) { accepted = true }
            return accepted
        }

        fun onSet(view: FakeHandle, intensity: Float) {
            val onMainThread = main.isMain
            // Same production helper and hook-entry-before-proceed wiring, including async repaint.
            state.onIntensity(view, intensity, main::dispatch) {
                if (tint(view, repaint = !onMainThread) && onMainThread) cache.invalidate(view)
            }
        }

        fun handle(intensity: Float = 0.4f, dark: Int = 0xff123456.toInt(), light: Int = 0xffabcdef.toInt()): FakeHandle = FakeHandle(dark, light).also { view ->
            view.beforeSet = { value -> onSet(view, value) }
            view.setDarkIntensity(intensity)
        }

        fun assertRestored(view: FakeHandle, intensity: Float) {
            assertFalse(state.isTinted(view))
            assertEquals(view.originalDark, view.dark)
            assertEquals(view.originalLight, view.light)
            assertEquals(view.originalDark, view.paintedDark)
            assertEquals(view.originalLight, view.paintedLight)
            assertEquals(intensity, view.paintedIntensity, 0f)
        }
    }

    @Test fun restoreUsesOriginalColorsAndLatestExternalIntensityEvenWhenCached() {
        val f = Fixture()
        val view = f.handle(0.1f)
        view.setDarkIntensity(0.85f)
        val paints = view.paints
        f.state.setEnabled(false)
        f.assertRestored(view, 0.85f)
        assertEquals(paints + 1, view.paints)
        assertEquals(1, view.invalidates)
    }

    @Test fun restoringSetterCannotRetintOrReplaceTheLatestIntensity() {
        val f = Fixture()
        val view = f.handle(0.65f)
        var recordAccepted: Boolean? = null
        var tintAccepted: Boolean? = null
        view.beforeSet = {
            recordAccepted = f.record(view, 0.01f)
            tintAccepted = f.tint(view)
        }
        f.state.setEnabled(false)
        assertEquals(false, recordAccepted)
        assertEquals(false, tintAccepted)
        f.assertRestored(view, 0.65f)
    }

    @Test fun disabledSubsequentColorSettersAndRefreshesStayUntinted() {
        val f = Fixture()
        val view = f.handle()
        f.state.setEnabled(false)
        view.setDarkIntensity(0.2f)
        view.setDarkIntensity(0.9f)
        assertFalse(f.tint(view, repaint = true))
        f.state.setEnabled(false)
        f.assertRestored(view, 0.9f)
    }

    @Test fun disableRestoresEveryLiveHandleAcrossViewGenerations() {
        val f = Fixture()
        val oldHandle = f.handle(0.1f, 0xff223344.toInt(), 0xff445566.toInt())
        val hiddenHandle = f.handle(0.5f, 0xff102030.toInt(), 0xff302010.toInt())
        val currentHandle = f.handle(0.9f)
        // None needs to be the current/ready/attached handle for the restoration chain.
        f.state.setEnabled(false)
        f.assertRestored(oldHandle, 0.1f)
        f.assertRestored(hiddenHandle, 0.5f)
        f.assertRestored(currentHandle, 0.9f)
    }

    @Test fun partialRestoreWriteFailureKeepsMarkerAndRetries() {
        val f = Fixture()
        val view = f.handle()
        view.failWrite = true
        f.state.setEnabled(false)
        assertTrue(f.state.isTinted(view))
        assertEquals(view.originalDark, view.dark)
        assertNotEquals(view.originalLight, view.light)
        assertEquals(1, f.errors.size)
        view.failWrite = false
        f.state.setEnabled(false)
        f.assertRestored(view, 0.4f)
    }

    @Test fun repaintFailureKeepsMarkerEvenAfterBothFieldsWereRestored() {
        val f = Fixture()
        val view = f.handle(0.7f)
        view.failPaint = true
        f.state.setEnabled(false)
        assertTrue(f.state.isTinted(view))
        assertEquals(view.originalDark, view.dark)
        assertEquals(view.originalLight, view.light)
        assertNotEquals(view.originalDark, view.paintedDark)
        view.failPaint = false
        f.state.setEnabled(false)
        f.assertRestored(view, 0.7f)
    }

    @Test fun restoreRetryUsesIntensityChangedAfterTheFirstFailure() {
        val f = Fixture()
        val view = f.handle(0.1f)
        view.failPaint = true
        f.state.setEnabled(false)
        assertTrue(f.state.isTinted(view))
        assertThrows(IllegalStateException::class.java) { view.setDarkIntensity(0.9f) }
        view.failPaint = false
        f.state.setEnabled(false)
        f.assertRestored(view, 0.9f)
    }

    @Test fun failedFinalInvalidationAlsoRemainsRetryable() {
        val f = Fixture()
        val view = f.handle()
        view.failInvalidate = true
        f.state.setEnabled(false)
        assertTrue(f.state.isTinted(view))
        view.failInvalidate = false
        f.state.setEnabled(false)
        f.assertRestored(view, 0.4f)
        assertEquals(1, view.invalidates)
    }

    @Test fun oneFailedHandleDoesNotPreventRestoringTheOthers() {
        val f = Fixture()
        val failed = f.handle(0.2f)
        val other = f.handle(0.8f)
        failed.failPaint = true
        f.state.setEnabled(false)
        assertTrue(f.state.isTinted(failed))
        f.assertRestored(other, 0.8f)
        failed.failPaint = false
        f.state.setEnabled(false)
        f.assertRestored(failed, 0.2f)
    }

    @Test fun partialTintWriteIsTrackedBeforeTheFirstWrite() {
        val f = Fixture()
        val view = FakeHandle()
        assertTrue(f.record(view, 0.3f))
        view.failWrite = true
        assertFalse(f.tint(view))
        assertTrue(f.state.isTinted(view))
        assertNotEquals(view.originalDark, view.dark)
        view.failWrite = false
        f.state.setEnabled(false)
        f.assertRestored(view, 0.3f)
    }

    @Test fun reenableUsesOriginalRgbAndIntensityUpdatedWhileDisabled() {
        val f = Fixture()
        val view = f.handle(0.1f)
        f.state.setEnabled(false)
        view.setDarkIntensity(0.75f)
        f.state.setEnabled(true)
        assertTrue(f.state.apply(view, repaintNow = true) {
            (it.dark and 0x00ffffff or (0xee shl 24)) to (it.light and 0x00ffffff or (0xdd shl 24))
        })
        assertEquals(0xee123456.toInt(), view.dark)
        assertEquals(0xddabcdef.toInt(), view.light)
        assertEquals(0.75f, view.paintedIntensity, 0f)
        f.state.setEnabled(false)
        f.assertRestored(view, 0.75f)
    }

    @Test fun refreshReentryDoesNotClobberExternalIntensityOrRecurse() {
        val f = Fixture()
        val view = f.handle(0.8f)
        var attempts = 0
        var accepted = 0
        view.beforeSet = {
            attempts++
            if (f.record(view, 0.01f)) accepted++
            if (f.tint(view, repaint = true)) accepted++
        }
        assertTrue(f.tint(view, repaint = true))
        f.state.setEnabled(false)
        assertEquals(2, attempts)
        assertEquals(0, accepted)
        f.assertRestored(view, 0.8f)
    }

    @Test fun repeatedFailuresHaveBoundedLogsButEveryHandleRemainsRetryable() {
        val f = Fixture()
        val views = List(20) { f.handle() }
        views.forEach { it.failPaint = true }
        repeat(5) { f.state.setEnabled(false) }
        assertEquals(1, f.errors.size)
        assertTrue(views.all(f.state::isTinted))
        f.now = 29_999L
        f.state.setEnabled(false)
        assertEquals(1, f.errors.size)
        f.now = 30_000L
        f.state.setEnabled(false)
        assertEquals(2, f.errors.size)
        views.forEach { it.failPaint = false }
        f.state.setEnabled(false)
        views.forEach { f.assertRestored(it, 0.4f) }
    }

    @Test fun missingCaptureDoesNotWriteAnyColors() {
        val f = Fixture()
        val view = FakeHandle()
        f.failRead = true
        assertFalse(f.record(view, 0.4f))
        assertFalse(f.tint(view))
        assertFalse(f.state.isTinted(view))
        assertEquals(view.originalDark, view.dark)
        assertEquals(view.originalLight, view.light)
        assertEquals(1, f.errors.size)
    }

    @Test fun untrackedAndDisabledViewsCannotBeTinted() {
        val f = Fixture()
        val view = FakeHandle()
        assertFalse(f.tint(view))
        f.state.setEnabled(false)
        assertTrue(f.record(view, 0.4f))
        assertFalse(f.tint(view))
        assertFalse(f.state.isTinted(view))
    }

    @Test fun missingOptionalIntensityCacheStillInvokesTheRealRepaint() {
        class UncachedHandle { var dark = 1; var light = 2; var paints = 0; var intensity = 0f }
        val cache = HandleIntensityCache()
        var cacheHit: Boolean? = null
        val state = HandleColorState<UncachedHandle>(
            readColors = { it.dark to it.light },
            writeColors = { view, dark, light -> view.dark = dark; view.light = light },
            repaint = { view, intensity -> cacheHit = cache.invalidate(view); view.paints++; view.intensity = intensity },
            onFailure = { throw AssertionError(it) },
            elapsedMillis = { 0L },
        )
        val view = UncachedHandle()
        state.setEnabled(true)
        state.onIntensity(view, 0.7f, onMain = { it() }) {}
        assertTrue(state.apply(view) { 3 to 4 })
        state.setEnabled(false)
        assertEquals(false, cacheHit)
        assertEquals(1, view.paints)
        assertEquals(0.7f, view.intensity, 0f)
        assertEquals(1, view.dark)
        assertEquals(2, view.light)
        assertFalse(state.isTinted(view))
    }

    @Test fun olderBackgroundSetterCannotOverwriteANewerMainSetterBeforeDisable() {
        val f = Fixture()
        val view = f.handle(0.4f)
        f.main.background { view.setDarkIntensity(0.1f) }
        assertEquals(1, f.main.pending.size)
        view.setDarkIntensity(0.9f) // Overtakes the already captured background event.
        val paints = view.paints
        f.main.drain()
        assertEquals(paints, view.paints) // Stale callbacks cannot enter tint or repaint.
        assertEquals(0.9f, view.paintedIntensity, 0f)
        f.state.setEnabled(false)
        f.assertRestored(view, 0.9f)
    }

    @Test fun staleBackgroundSetterAfterDisableCannotRetintOrRepaintTheOldValue() {
        val f = Fixture()
        val view = f.handle(0.4f)
        f.main.background { view.setDarkIntensity(0.1f) }
        view.setDarkIntensity(0.9f)
        f.state.setEnabled(false)
        val paints = view.paints
        f.main.drain()
        assertEquals(paints, view.paints)
        f.assertRestored(view, 0.9f)
    }

    @Test fun intensityOrderingIsPerLiveWeakViewNotAGlobalDeliveredCutoff() {
        val f = Fixture()
        val oldView = f.handle(0.1f, 0xff102030.toInt(), 0xff403020.toInt())
        val currentView = f.handle(0.5f)
        f.main.background { oldView.setDarkIntensity(0.2f) }
        currentView.setDarkIntensity(0.8f)
        f.main.drain() // Older globally, but still the newest event for oldView.
        assertEquals(0.2f, oldView.paintedIntensity, 0f)
        f.state.setEnabled(false)
        f.assertRestored(oldView, 0.2f)
        f.assertRestored(currentView, 0.8f)
    }

    @Test fun refreshAndRestoreSetterReentryConsumeNoExternalSequence() {
        val f = Fixture()
        val view = f.handle(0.6f)
        val before = f.state.captureIntensity(0.7f)!!
        assertTrue(f.tint(view, repaint = true))
        f.state.setEnabled(false)
        val after = f.state.captureIntensity(0.8f)!!
        assertEquals(before.sequence + 1L, after.sequence)
        assertTrue(f.main.pending.isEmpty())
        f.assertRestored(view, 0.6f)
    }

    @Test fun failedInternalRepaintClearsTheEntryGuardForTheNextExternalSetter() {
        val f = Fixture()
        val view = f.handle(0.4f)
        val before = f.state.captureIntensity(0.5f)!!
        view.failPaint = true
        assertFalse(f.tint(view, repaint = true))
        view.failPaint = false
        val after = f.state.captureIntensity(0.6f)!!
        assertEquals(before.sequence + 1L, after.sequence)
        view.setDarkIntensity(0.9f)
        f.state.setEnabled(false)
        f.assertRestored(view, 0.9f)
    }

    @Test fun mainInternalWriteDoesNotSuppressAConcurrentExternalBackgroundSetter() {
        val f = Fixture()
        val view = f.handle(0.4f)
        var launchBackground = true
        view.beforeSet = { value ->
            f.onSet(view, value)
            if (launchBackground && f.main.isMain) {
                launchBackground = false
                f.main.background { view.setDarkIntensity(0.95f) }
            }
        }
        assertTrue(f.tint(view, repaint = true))
        assertEquals(1, f.main.pending.size)
        assertEquals(0.4f, view.paintedIntensity, 0f)
        f.main.drain()
        assertEquals(0.95f, view.paintedIntensity, 0f)
        f.state.setEnabled(false)
        f.assertRestored(view, 0.95f)
    }

    @Test fun concurrentHookEntrySequencesAreUniqueAndMonotonicWithoutAnyViewMap() {
        val f = Fixture()
        val workers = Executors.newFixedThreadPool(4)
        try {
            val batches = List(4) {
                workers.submit<List<Long>> { List(100) { f.state.captureIntensity(it.toFloat())!!.sequence } }
            }.map { it.get(5, TimeUnit.SECONDS) }
            batches.forEach { batch -> assertTrue(batch.zipWithNext().all { (a, b) -> a < b }) }
            assertEquals((1L..400L).toList(), batches.flatten().sorted())
        } finally { workers.shutdownNow() }
    }
}
