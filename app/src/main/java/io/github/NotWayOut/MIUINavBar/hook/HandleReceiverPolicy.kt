package io.github.NotWayOut.MIUINavBar.hook

import android.content.Context

/** Registration contract shared by the actual receiver installation and JVM tests. */
internal object HandleReceiverPolicy {
    enum class Channel { CONFIG_AND_BLUR, USER_PRESENT }

    fun register(sdk: Int, channel: Channel, legacy: () -> Unit, flagged: (Int) -> Unit) {
        if (sdk < 33) {
            legacy()
        } else {
            // Settings and HOME run under other UIDs, even for package-targeted broadcasts.
            flagged(if (channel == Channel.CONFIG_AND_BLUR) Context.RECEIVER_EXPORTED
                else Context.RECEIVER_NOT_EXPORTED)
        }
    }
}
