package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.ParseIgnoreReason
import io.github.twc528491.betterledger.domain.sensing.PrefilterRejectionReason
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.ZoneOffset

class SensingDiagnosticsTest {

    private var now = 1_700_000_000_000L
    private val diagnostics = SensingDiagnostics(clock = { now }, zone = { ZoneOffset.UTC })

    private val dayMs = 24L * 60L * 60L * 1000L

    @Test
    fun `监听服务连接状态随系统回调变化，初始为尚未连接`() {
        assertEquals(ListenerConnectionState.NEVER_CONNECTED, diagnostics.snapshot.value.listenerState)
        assertFalse(diagnostics.snapshot.value.isConnected)

        diagnostics.onListenerConnected()
        assertTrue(diagnostics.snapshot.value.isConnected)
        assertEquals(now, diagnostics.snapshot.value.lastConnectedAt)

        now += 5_000
        diagnostics.onListenerDisconnected()
        assertEquals(ListenerConnectionState.DISCONNECTED, diagnostics.snapshot.value.listenerState)
        assertEquals(now, diagnostics.snapshot.value.lastDisconnectedAt)

        now += 1_000
        diagnostics.onRebindRequested()
        assertEquals(now, diagnostics.snapshot.value.lastRebindRequestedAt)
    }

    @Test
    fun `收到、预过滤拒绝、解析忽略与识别成功各自计数`() {
        diagnostics.recordReceived(NotificationSourceCategory.ALIPAY)
        diagnostics.recordReceived(NotificationSourceCategory.WECHAT)
        diagnostics.recordReceived(NotificationSourceCategory.SMS)
        diagnostics.recordOngoingSkipped()
        diagnostics.recordPrefilterRejected(PrefilterRejectionReason.MISSING_AMOUNT)
        diagnostics.recordPrefilterRejected(PrefilterRejectionReason.MISSING_AMOUNT)
        diagnostics.recordPrefilterRejected(PrefilterRejectionReason.VERIFICATION_CODE)
        diagnostics.recordFormalOutcome(FormalSignalOutcome.ParseIgnored(ParseIgnoreReason.NO_MATCHING_RULE))
        diagnostics.recordFormalOutcome(FormalSignalOutcome.AutoBookkeepingDisabled)
        diagnostics.recordFormalOutcome(FormalSignalOutcome.IgnoredSameNotification)
        diagnostics.recordFormalOutcome(FormalSignalOutcome.Created("p1", emptySet()))
        diagnostics.recordFormalOutcome(FormalSignalOutcome.CrossSourceMerged("p1"))

        val today = diagnostics.snapshot.value.today
        assertEquals(3, today.received)
        assertEquals(1, today.skippedOngoing)
        assertEquals(3, today.prefilterRejectedTotal)
        assertEquals(2, today.prefilterRejected[PrefilterRejectionReason.MISSING_AMOUNT])
        assertEquals(1, today.parseIgnoredTotal)
        assertEquals(1, today.parseIgnored[ParseIgnoreReason.NO_MATCHING_RULE])
        assertEquals(1, today.droppedAutoBookkeepingOff)
        assertEquals(1, today.duplicateIgnored)
        assertEquals(2, today.recognized)
        assertEquals(NotificationSourceCategory.SMS, diagnostics.snapshot.value.lastReceivedCategory)
    }

    @Test
    fun `跨天后今日计数自动归零，连接状态与最近收到时间保留`() {
        diagnostics.onListenerConnected()
        diagnostics.recordReceived(NotificationSourceCategory.WECHAT)
        diagnostics.recordFormalOutcome(FormalSignalOutcome.Created("p1", emptySet()))
        assertEquals(1, diagnostics.snapshot.value.today.recognized)

        now += dayMs
        diagnostics.refresh()

        val snapshot = diagnostics.snapshot.value
        assertEquals(0, snapshot.today.received)
        assertEquals(0, snapshot.today.recognized)
        assertTrue(snapshot.isConnected)
        assertEquals(NotificationSourceCategory.WECHAT, snapshot.lastReceivedCategory)
    }

    @Test
    fun `处理异常只记录异常类名，绝不记录异常消息里的通知内容`() {
        val secret = "已支付¥88.00 收款方：某某商店"
        diagnostics.recordProcessingError(IOException(secret))

        val snapshot = diagnostics.snapshot.value
        assertEquals(1, snapshot.today.errors)
        assertEquals("IOException", snapshot.today.lastErrorClass)
        assertFalse(snapshot.toString().contains("88.00"))
        assertFalse(snapshot.toString().contains("某某商店"))
    }

    @Test
    fun `guard 吞掉普通异常并计数，取消异常必须继续向外传播`() {
        val result = diagnostics.guard<Int> { throw IllegalStateException("boom 含通知文本") }
        assertNull(result)
        assertEquals(1, diagnostics.snapshot.value.today.errors)
        assertEquals("IllegalStateException", diagnostics.snapshot.value.today.lastErrorClass)

        assertEquals(7, diagnostics.guard { 7 })
        assertEquals(1, diagnostics.snapshot.value.today.errors)

        try {
            diagnostics.guard<Unit> { throw CancellationException("cancelled") }
            fail("CancellationException 必须传播")
        } catch (expected: CancellationException) {
            // 取消不算处理异常
        }
        assertEquals(1, diagnostics.snapshot.value.today.errors)
    }

    @Test
    fun `诊断快照没有任何可以存放通知正文的字段`() {
        // 防回归：快照与计数对象里只能是数字、时间戳、枚举与类名；若新增 String 字段需要有意识地修改这里。
        val stringFields = (SensingDiagnosticsSnapshot::class.java.declaredFields + SensingDayCounters::class.java.declaredFields)
            .filter { it.type == String::class.java }
            .map { it.name }
        assertEquals(listOf("lastErrorClass"), stringFields)
    }
}
