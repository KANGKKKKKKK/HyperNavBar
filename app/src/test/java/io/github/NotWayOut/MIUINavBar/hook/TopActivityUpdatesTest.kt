package io.github.NotWayOut.MIUINavBar.hook

import java.lang.reflect.Method
import org.junit.Assert.*
import org.junit.Test

class TopActivityUpdatesTest {
    private data class Top(val pkg: String, val activity: String = "Main")
    private interface Observer {
        val top: Top?
        val smallWindow: Boolean
    }

    /** Models the APK's center: update/constructor, stack and freeform all call notifyListeners. */
    private class ModernObserver(private val after: (Method, Observer) -> Unit, initial: Top?) : Observer {
        override var top: Top? = initial
        override var smallWindow = false
        var runningTask = initial
        var centerCalls = 0
        var movedCalls = 0
        var stackCalls = 0
        init { updateTopActivity(initial) }

        fun notifyListeners() {
            centerCalls++
            // Hook's after-proceed callback runs even if the ROM's listener body deduplicates.
            after(javaClass.getDeclaredMethod("notifyListeners"), this)
        }
        fun updateTopActivity(task: Top?) { top = task; notifyListeners() }
        fun onTaskMovedToFront(task: Top) {
            movedCalls++
            updateTopActivity(task)
            notifyListeners()
            after(javaClass.getDeclaredMethod("onTaskMovedToFront", Top::class.java), this)
        }
        fun onTaskStackChanged() {
            stackCalls++
            updateTopActivity(runningTask)
            notifyListeners()
        }
        fun freeformChanged(task: Top?, small: Boolean) {
            smallWindow = small
            updateTopActivity(task)
            notifyListeners()
        }
    }

    private class FallbackObserver(private val after: (Method, Observer) -> Unit) : Observer {
        override var top: Top? = null
        override var smallWindow = false
        fun onTaskMovedToFront(task: Top) {
            top = task
            after(javaClass.getDeclaredMethod("onTaskMovedToFront", Top::class.java), this)
        }
        fun onTaskMovedToFront() {} // Not the original one-argument fallback.
    }
    private class WrongCenter {
        fun notifyListeners(ignored: Int) {}
        fun onTaskMovedToFront(task: Top) {}
    }
    private class NoNotification { fun updateTopActivity(task: Top) {} }
    private data class Snapshot(val launcher: String?, val inHome: Boolean, val blur: Boolean, val smallWindow: Boolean)

    private class MainQueue {
        var isMain = true
        val pending = ArrayDeque<() -> Unit>()
        fun dispatch(block: () -> Unit) { if (isMain) block() else pending.addLast(block) }
        fun background(block: () -> Unit) {
            isMain = false
            try { block() } finally { isMain = true }
        }
        fun drain() { check(isMain); while (pending.isNotEmpty()) pending.removeFirst()() }
    }

    private class Fixture(clazz: Class<*> = ModernObserver::class.java, isAboveU: Boolean = true) {
        val main = MainQueue()
        val state = LauncherState<Top>()
        var resolvedHome: String? = "launcher.a"
        var resolutions = 0
        var topReads = 0
        val changed = mutableListOf<Snapshot>()
        val selected = TopActivityUpdates.notificationMethod(clazz, isAboveU)
        val installed = listOf(selected) // The production path installs only this single Method.
        val updates = TopActivityUpdates<Observer, Top>(
            launcherState = state,
            onMain = main::dispatch,
            readTop = { check(main.isMain); topReads++; it?.top },
            topPackage = { it.pkg },
            readSmallWindow = { check(main.isMain); it?.smallWindow == true },
            resolveHome = { check(main.isMain); resolutions++; resolvedHome },
            onChanged = {
                check(main.isMain)
                changed += Snapshot(state.launcherPackage, state.isInHome, state.blurActive, it?.smallWindow == true)
            },
        )
        // This is the same after-proceed -> onNotification bridge used by the real module hook.
        fun after(method: Method, observer: Observer) {
            if (method in installed) updates.onNotification(observer)
        }
        fun modern(initial: Top? = null) = ModernObserver(::after, initial)
        fun fallback() = FallbackObserver(::after)
    }

    @Test fun noArgumentCenterIsPreferredAndTheMovedWrapperIsNotAlsoHooked() {
        val f = Fixture()
        assertEquals("notifyListeners", f.selected.name)
        assertEquals(0, f.selected.parameterCount)
        assertEquals(java.lang.Void.TYPE, f.selected.returnType)
        assertEquals(1, f.installed.size)
        val observer = f.modern(Top("launcher.a"))
        observer.onTaskMovedToFront(Top("app"))
        assertEquals(1, observer.movedCalls)
        assertEquals(3, observer.centerCalls) // Initial update, moved update, explicit center call.
        assertEquals(3, f.resolutions) // No fourth delivery from a second wrapper hook.
        assertEquals(2, f.changed.size)
        assertFalse(f.state.isInHome)
    }

    @Test fun aCenterWithArgumentsDoesNotMaskTheOriginalFallback() {
        val selected = TopActivityUpdates.notificationMethod(WrongCenter::class.java, isAboveU = true)
        assertEquals("onTaskMovedToFront", selected.name)
        assertEquals(listOf(Top::class.java), selected.parameterTypes.toList())
    }

    @Test fun absentCenterSelectsOnlyTheOneArgumentFallbackAndWiresItsUpdates() {
        val f = Fixture(FallbackObserver::class.java)
        assertEquals("onTaskMovedToFront", f.selected.name)
        assertEquals(1, f.selected.parameterCount)
        val observer = f.fallback()
        observer.onTaskMovedToFront(Top("launcher.a"))
        assertTrue(f.state.isInHome)
        f.state.setBlurHint(true)
        f.resolvedHome = "launcher.b"
        observer.onTaskMovedToFront(Top("launcher.a"))
        assertFalse(f.state.isInHome)
        assertFalse(f.state.blurActive)
        assertEquals("launcher.b", f.state.launcherPackage)
        assertEquals(2, f.resolutions)
    }

    @Test fun android12And13KeepTheExactNoArgumentNotificationSelection() {
        for (sdk in 31..33) {
            val selected = TopActivityUpdates.notificationMethod(ModernObserver::class.java, isAboveU = sdk >= 34)
            assertEquals(ModernObserver::class.java.getDeclaredMethod("notifyListeners"), selected)
            val f = Fixture(isAboveU = sdk >= 34)
            f.modern(Top("launcher.a")).updateTopActivity(Top("app"))
            assertEquals(2, f.resolutions)
            assertFalse(f.state.isInHome)
        }
    }

    @Test fun preUWithoutTheLegacyCenterStillFailsRatherThanChangingItsPath() {
        assertThrows(NoSuchMethodException::class.java) {
            TopActivityUpdates.notificationMethod(FallbackObserver::class.java, isAboveU = false)
        }
    }

    @Test fun noCompatibleMethodFailsWithoutHookingAnUnrelatedUpdate() {
        assertThrows(NoSuchElementException::class.java) {
            TopActivityUpdates.notificationMethod(NoNotification::class.java, isAboveU = true)
        }
    }

    @Test fun constructorInitializationAlreadyReachesTheCenterWithoutAConstructorHook() {
        val f = Fixture()
        val observer = f.modern(Top("launcher.a"))
        assertEquals(1, observer.centerCalls)
        assertEquals(0, observer.movedCalls)
        assertEquals(1, f.topReads)
        assertEquals(1, f.resolutions)
        assertTrue(f.state.isInHome)
        assertEquals(listOf("notifyListeners"), f.installed.map { it.name })
    }

    @Test fun directTopUpdateReachesSharedStateWithoutAMovedCallback() {
        val f = Fixture()
        val observer = f.modern(Top("app"))
        observer.updateTopActivity(Top("launcher.a"))
        assertEquals(0, observer.movedCalls)
        assertTrue(f.state.isInHome)
        assertEquals(2, f.changed.size)
    }

    @Test fun stackAndFreeformEventsReachTheCenterIncludingSmallWindowChanges() {
        val f = Fixture()
        val observer = f.modern(Top("app"))
        observer.runningTask = Top("launcher.a")
        observer.onTaskStackChanged()
        assertTrue(f.state.isInHome)
        assertEquals(1, observer.stackCalls)
        observer.freeformChanged(Top("launcher.a"), small = true)
        assertTrue(f.state.isInHome)
        assertTrue(f.changed.last().smallWindow)
        observer.freeformChanged(Top("app"), small = false)
        assertFalse(f.state.isInHome)
        assertFalse(f.changed.last().smallWindow)
        assertEquals(0, observer.movedCalls)
        assertEquals(4, f.changed.size) // Double center calls are deduplicated in shared state.
    }

    @Test fun duplicateCenterCallsStillResolveHomeButDoNotRepeatVisualUpdates() {
        val f = Fixture()
        val observer = f.modern(Top("launcher.a"))
        f.state.setBlurHint(true)
        repeat(3) { observer.notifyListeners() }
        assertEquals(4, f.resolutions)
        assertEquals(1, f.changed.size)
        assertTrue(f.state.blurActive)
    }

    @Test fun centerEventsDetectLauncherAToBToAWithIdenticalTopAndClearOldBlur() {
        val f = Fixture()
        val observer = f.modern(Top("launcher.a"))
        f.state.setBlurHint(true)
        f.resolvedHome = "launcher.b"
        observer.notifyListeners()
        assertFalse(f.state.isInHome)
        assertFalse(f.state.blurActive)
        assertEquals("launcher.b", f.changed.last().launcher)
        f.state.setBlurHint(true)
        f.resolvedHome = "launcher.a"
        observer.notifyListeners()
        assertTrue(f.state.isInHome)
        assertFalse(f.state.blurActive)
        assertEquals("launcher.a", f.changed.last().launcher)
        assertEquals(3, f.resolutions)
        assertEquals(3, f.changed.size)
        assertEquals(0, observer.movedCalls)
    }

    @Test fun backgroundCenterDeliveryReadsTheLatestObserverAndHomeOnlyOnMain() {
        val f = Fixture()
        val observer = f.modern(Top("launcher.a"))
        f.main.background { observer.updateTopActivity(Top("old.app")) }
        assertEquals(1, f.main.pending.size)
        assertEquals(1, f.topReads)
        assertEquals(1, f.resolutions)
        observer.top = Top("launcher.b")
        f.resolvedHome = "launcher.b"
        f.main.drain()
        assertTrue(f.state.isInHome)
        assertEquals("launcher.b", f.state.launcherPackage)
        assertEquals(2, f.topReads)
        assertEquals(2, f.resolutions)
    }

    @Test fun unlockResolvesHomeWithoutAnObserverAndCannotInventATop() {
        val f = Fixture()
        f.resolvedHome = "launcher.b"
        f.updates.onUserPresent()
        assertFalse(f.state.isInHome)
        assertEquals("launcher.b", f.state.launcherPackage)
        assertEquals(1, f.resolutions)
        assertEquals(1, f.changed.size)
        f.resolvedHome = "android"
        f.updates.onUserPresent()
        assertNull(f.state.launcherPackage)
        assertFalse(f.state.isInHome)
    }

    @Test fun unlockSharesTheLastObserverAndForcesRefreshEvenWithoutACenterEvent() {
        val f = Fixture()
        val observer = f.modern(Top("launcher.a"))
        f.state.setBlurHint(true)
        observer.top = Top("launcher.b")
        f.resolvedHome = "launcher.b"
        f.updates.onUserPresent()
        assertTrue(f.state.isInHome)
        assertFalse(f.state.blurActive)
        assertEquals(1, observer.centerCalls)
        f.updates.onUserPresent()
        assertEquals(3, f.changed.size)
        assertEquals(3, f.resolutions)
    }
}
