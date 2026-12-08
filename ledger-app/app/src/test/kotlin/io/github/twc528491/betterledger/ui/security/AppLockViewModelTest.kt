package io.github.twc528491.betterledger.ui.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockViewModelTest {

    private val timeout = AppLockViewModel.LOCK_TIMEOUT_MS

    @Test
    fun relocksOnlyAfterTheTimeout() {
        assertFalse(AppLockViewModel.shouldRelock(enabled = true, stoppedAt = 1_000L, now = 1_000L + timeout))
        assertTrue(AppLockViewModel.shouldRelock(enabled = true, stoppedAt = 1_000L, now = 1_001L + timeout))
    }

    @Test
    fun neverRelocksWhenDisabledOrNotStopped() {
        assertFalse(AppLockViewModel.shouldRelock(enabled = false, stoppedAt = 0L, now = timeout * 10))
        // 旋转屏幕等重建不记录离开时间。
        assertFalse(AppLockViewModel.shouldRelock(enabled = true, stoppedAt = null, now = timeout * 10))
    }
}
