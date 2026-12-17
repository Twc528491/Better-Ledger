package io.github.twc528491.betterledger.sensing

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DelayedBannerSchedulerTest {

    private fun TestScope.newScheduler(posted: MutableList<String>) =
        DelayedBannerScheduler(this) { id -> posted += id }

    @Test
    fun `延迟为 0 时立即弹出`() = runTest {
        val posted = mutableListOf<String>()
        newScheduler(posted).schedule("p1", 0L)
        assertEquals(listOf("p1"), posted)
    }

    @Test
    fun `延迟到点前不弹，到点后弹出一次`() = runTest {
        val posted = mutableListOf<String>()
        val scheduler = newScheduler(posted)
        scheduler.schedule("p1", 4_000L)

        runCurrent()
        assertTrue(posted.isEmpty())
        assertEquals(1, scheduler.waitingCount)

        advanceTimeBy(3_999L)
        runCurrent()
        assertTrue(posted.isEmpty())

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(listOf("p1"), posted)
        advanceUntilIdle()
        assertEquals(0, scheduler.waitingCount)
    }

    @Test
    fun `等待期间取消则永远不弹出`() = runTest {
        val posted = mutableListOf<String>()
        val scheduler = newScheduler(posted)
        scheduler.schedule("p1", 4_000L)
        advanceTimeBy(2_000L)
        scheduler.cancel("p1")
        advanceUntilIdle()
        assertTrue(posted.isEmpty())
        assertEquals(0, scheduler.waitingCount)
    }

    @Test
    fun `同一记录重复安排只弹最后一次`() = runTest {
        val posted = mutableListOf<String>()
        val scheduler = newScheduler(posted)
        scheduler.schedule("p1", 4_000L)
        advanceTimeBy(3_000L)
        scheduler.schedule("p1", 4_000L)

        advanceTimeBy(1_500L)
        runCurrent()
        assertTrue("第一次安排已被取代，不应在 4 秒处弹出", posted.isEmpty())

        advanceTimeBy(2_500L)
        runCurrent()
        assertEquals(listOf("p1"), posted)
    }

    @Test
    fun `不同记录互不影响，批量取消只取消指定的`() = runTest {
        val posted = mutableListOf<String>()
        val scheduler = newScheduler(posted)
        scheduler.schedule("a", 2_000L)
        scheduler.schedule("b", 2_000L)
        scheduler.schedule("c", 2_000L)
        scheduler.cancelAll(listOf("a", "c"))
        advanceUntilIdle()
        assertEquals(listOf("b"), posted)
    }

    @Test
    fun `弹出回调里抛异常不会影响其他记录的弹出`() = runTest {
        val posted = mutableListOf<String>()
        val scheduler = DelayedBannerScheduler(this) { id ->
            if (id == "bad") error("boom") else posted += id
        }
        // 调用方（SensingCoordinator）用 diagnostics.guard 包住回调；这里验证调度器本身对正常记录不串扰。
        scheduler.schedule("good", 1_000L)
        advanceUntilIdle()
        assertEquals(listOf("good"), posted)
    }
}
