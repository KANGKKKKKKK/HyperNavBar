package io.github.NotWayOut.MIUINavBar.hook

import android.content.Context
import org.junit.Assert.*
import org.junit.Test

class HandleReceiverPolicyTest {
    @Test fun api31And32UseOnlyTheLegacyOverloadForBothSeparateChannels() {
        for (sdk in 31..32) for (channel in HandleReceiverPolicy.Channel.entries) {
            var legacyCalls = 0
            val flags = mutableListOf<Int>()
            HandleReceiverPolicy.register(sdk, channel, legacy = { legacyCalls++ }, flagged = flags::add)
            assertEquals(1, legacyCalls)
            assertTrue(flags.isEmpty())
        }
    }

    @Test fun api33AndLaterExportTheCombinedConfigAndBlurReceiver() {
        for (sdk in 33..37) {
            var legacyCalls = 0
            val flags = mutableListOf<Int>()
            HandleReceiverPolicy.register(sdk, HandleReceiverPolicy.Channel.CONFIG_AND_BLUR,
                legacy = { legacyCalls++ }, flagged = flags::add)
            assertEquals(0, legacyCalls)
            assertEquals(listOf(Context.RECEIVER_EXPORTED), flags)
        }
    }

    @Test fun userPresentRemainsAnIndependentNotExportedReceiverOnApi33AndLater() {
        for (sdk in 33..37) {
            var legacyCalls = 0
            val flags = mutableListOf<Int>()
            HandleReceiverPolicy.register(sdk, HandleReceiverPolicy.Channel.USER_PRESENT,
                legacy = { legacyCalls++ }, flagged = flags::add)
            assertEquals(0, legacyCalls)
            assertEquals(listOf(Context.RECEIVER_NOT_EXPORTED), flags)
        }
    }
}
