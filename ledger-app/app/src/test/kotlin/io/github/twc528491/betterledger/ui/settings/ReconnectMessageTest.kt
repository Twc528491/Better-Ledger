package io.github.twc528491.betterledger.ui.settings

import io.github.twc528491.betterledger.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ReconnectMessageTest {
    @Test
    fun `只有确实连着才说已经连上`() {
        assertEquals(R.string.set_auto_reconnect_requested, reconnectMessage(requested = true, connected = false))
        assertEquals(R.string.set_auto_reconnect_skipped, reconnectMessage(requested = false, connected = true))
        assertEquals(R.string.set_auto_reconnect_not_sent, reconnectMessage(requested = false, connected = false))
    }
}
