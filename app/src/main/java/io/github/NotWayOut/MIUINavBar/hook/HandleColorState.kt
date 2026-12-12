package io.github.NotWayOut.MIUINavBar.hook

import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicLong

/** Main-thread, weak ownership of the ROM colors and the latest external intensity. */
internal class HandleColorState<T : Any>(
    private val readColors: (T) -> Pair<Int, Int>,
    private val writeColors: (T, Int, Int) -> Unit,
    private val repaint: (T, Float) -> Unit,
    private val onFailure: (Throwable) -> Unit,
    private val elapsedMillis: () -> Long,
) {
    data class Colors(val dark: Int, val light: Int, val intensity: Float)
    data class IntensityEvent(val sequence: Long, val intensity: Float)
    private class Entry(val dark: Int, val light: Int, var intensity: Float, var sequence: Long = 0L, var tinted: Boolean = false) {
        fun colors() = Colors(dark, light, intensity)
    }

    // Values never retain their key: obsolete/reinflated handles can be collected.
    private val handles = WeakHashMap<T, Entry>()
    // Only the counter and a handle-free, thread-local internal-write guard cross threads.
    private val intensitySequence = AtomicLong()
    private val internalWrite = ThreadLocal<Boolean>()
    private var enabled = false
    private var writing = false
    private var lastFailureMillis: Long? = null

    /** Allocate at hook entry, BEFORE dispatch. Internal setter re-entry consumes no sequence. */
    internal fun captureIntensity(intensity: Float): IntensityEvent? =
        if (internalWrite.get() == true) null else IntensityEvent(intensitySequence.incrementAndGet(), intensity)

    /** The production setter entry: stale queued work must not record, retint or repaint. */
    fun onIntensity(handle: T, intensity: Float, onMain: (() -> Unit) -> Unit, onRecorded: () -> Unit) {
        val event = captureIntensity(intensity) ?: return
        onMain {
            if (recordIntensity(handle, event)) onRecorded()
        }
    }

    private fun recordIntensity(handle: T, event: IntensityEvent): Boolean {
        if (writing) return false
        return try {
            val entry = handles.getOrPut(handle) {
                val (dark, light) = readColors(handle)
                Entry(dark, light, event.intensity)
            }
            // A main-thread setter can overtake an older background setter's queued callback.
            // Ordering is per weakly held view, not a global cutoff across view generations.
            if (event.sequence <= entry.sequence) return false
            entry.sequence = event.sequence
            entry.intensity = event.intensity
            true
        } catch (error: Throwable) {
            reportFailure(error)
            false
        }
    }

    /** Reconcile every invalidation, not just a transition: a failed restore is retryable. */
    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) restoreAll()
    }

    fun apply(handle: T, repaintNow: Boolean = false, tint: (Colors) -> Pair<Int, Int>): Boolean {
        if (!enabled || writing) return false
        val entry = handles[handle] ?: return false
        // Mark before either field write; even a partial write must be restored later.
        entry.tinted = true
        return mutate {
            val (dark, light) = tint(entry.colors())
            writeColors(handle, dark, light)
            if (repaintNow) repaint(handle, entry.intensity)
        }
    }

    private fun restoreAll() {
        if (writing) return
        // Repaint invokes the hooked setter. Snapshot live keys before entering that chain.
        handles.entries.map { it.key to it.value }.forEach { (handle, entry) ->
            if (entry.tinted && mutate {
                    writeColors(handle, entry.dark, entry.light)
                    repaint(handle, entry.intensity)
                }) {
                // Both fields AND the repaint completed. Failures keep this marker for retry.
                entry.tinted = false
            }
        }
    }

    private fun mutate(block: () -> Unit): Boolean {
        writing = true
        internalWrite.set(true)
        return try {
            block()
            true
        } catch (error: Throwable) {
            reportFailure(error)
            false
        } finally {
            internalWrite.remove()
            writing = false
        }
    }

    private fun reportFailure(error: Throwable) {
        val now = elapsedMillis()
        val last = lastFailureMillis
        if (last == null || now - last >= 30_000L) {
            lastFailureMillis = now
            onFailure(error)
        }
    }

    internal fun isTinted(handle: T): Boolean = handles[handle]?.tinted == true
}
