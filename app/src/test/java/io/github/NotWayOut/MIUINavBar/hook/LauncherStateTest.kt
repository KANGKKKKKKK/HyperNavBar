package io.github.NotWayOut.MIUINavBar.hook

import org.junit.Assert.*
import org.junit.Test

class LauncherStateTest {
    private data class Top(val pkg: String, val activity: String = "Main")

    @Test fun changingHomeAToBToAWithIdenticalTopDoesNotNeedAProcessRestart() {
        val state = LauncherState<Top>()
        val top = Top("launcher.a")
        var resolved = "launcher.a"
        var resolutions = 0
        fun update() = state.update(top, top.pkg, false) { resolutions++; resolved }
        assertTrue(update())
        assertTrue(state.isInHome)
        state.setBlurHint(true)
        assertTrue(state.blurActive)
        resolved = "launcher.b"
        assertTrue(update())
        assertFalse(state.isInHome)
        assertEquals("launcher.b", state.launcherPackage)
        assertFalse(state.blurActive)
        state.setBlurHint(true)
        resolved = "launcher.a"
        assertTrue(update())
        assertTrue(state.isInHome)
        assertEquals("launcher.a", state.launcherPackage)
        assertFalse(state.blurActive)
        assertEquals(3, resolutions)
    }

    @Test fun deduplicationStillResolvesHomeOnEveryTopEvent() {
        val state = LauncherState<Top>()
        val top = Top("launcher.a")
        var resolutions = 0
        assertTrue(state.update(top, top.pkg, false) { resolutions++; "launcher.a" })
        state.setBlurHint(true)
        assertFalse(state.update(top, top.pkg, false) { resolutions++; "launcher.a" })
        assertEquals(2, resolutions)
        assertTrue(state.isInHome)
        assertTrue(state.blurActive) // Only a launcher change discards this visual hint.
    }

    @Test fun componentAndSmallWindowChangesRemainRelevantEvents() {
        val state = LauncherState<Top>()
        val first = Top("app", "First")
        val second = Top("app", "Second")
        assertTrue(state.update(first, first.pkg, false) { "launcher.a" })
        assertTrue(state.update(second, second.pkg, false) { "launcher.a" })
        assertTrue(state.update(second, second.pkg, true) { "launcher.a" })
        assertFalse(state.update(second, second.pkg, true) { "launcher.a" })
        assertFalse(state.isInHome)
    }

    @Test fun invalidHomeResultsCannotIdentifyHomeOrSupplyABroadcastTarget() {
        listOf(null, "android", "com.android.systemui", "", " ").forEach { invalid ->
            val state = LauncherState<Top>()
            val top = invalid?.let { Top(it) }
            assertTrue(state.update(top, invalid, false) { invalid })
            assertFalse(state.isInHome)
            assertNull(state.launcherPackage)
            state.setBlurHint(true)
            assertFalse(state.blurActive)
        }
    }

    @Test fun invalidResolutionClearsThePreviousLaunchersHintAndHomeState() {
        listOf(null, "android", "com.android.systemui").forEach { invalid ->
            val state = LauncherState<Top>()
            val top = Top("launcher.a")
            state.update(top, top.pkg, false) { "launcher.a" }
            state.setBlurHint(true)
            assertTrue(state.update(top, top.pkg, false) { invalid })
            assertFalse(state.isInHome)
            assertFalse(state.blurActive)
            assertNull(state.launcherPackage)
            assertTrue(state.update(top, top.pkg, false) { "launcher.a" })
            assertTrue(state.isInHome)
            assertFalse(state.blurActive)
        }
    }

    @Test fun unlockWithoutAnObserverStillResolvesHomeAndClearsAStaleHint() {
        val state = LauncherState<Top>()
        state.update(null, null, false) { "launcher.a" }
        state.setBlurHint(true)
        var resolutions = 0
        assertTrue(state.update(null, null, false) { resolutions++; "launcher.b" })
        assertEquals(1, resolutions)
        assertFalse(state.isInHome)
        assertFalse(state.blurActive)
        val top = Top("launcher.b")
        assertTrue(state.update(top, top.pkg, false) { "launcher.b" })
        assertTrue(state.isInHome)
    }

    @Test fun nullTopAndNullHomeAreNeverMistakenForTheSameHome() {
        val state = LauncherState<Top>()
        assertTrue(state.update(null, null, false) { null })
        assertFalse(state.isInHome)
        assertFalse(state.update(null, null, false) { null })
        assertNull(state.launcherPackage)
    }

    @Test fun aNewLauncherCanIdentifyTheExistingTopAsHomeImmediately() {
        val state = LauncherState<Top>()
        val top = Top("launcher.b")
        state.update(top, top.pkg, false) { "launcher.a" }
        assertFalse(state.isInHome)
        assertTrue(state.update(top, top.pkg, false) { "launcher.b" })
        assertTrue(state.isInHome)
    }
}
