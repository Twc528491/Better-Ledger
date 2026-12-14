package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.PrefilterRejectionReason
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PaymentNotificationPipelineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val payment = RawPaymentSignal(
        packageName = "com.tencent.mm",
        title = "微信支付",
        text = "已支付¥25.00，收款方：星巴克",
        postTime = 1_700_000_000_000L,
        notificationKey = "0|com.tencent.mm|1|tag|1000",
    )

    private val alipayWithPromoTail = RawPaymentSignal(
        packageName = "com.eg.android.AlipayGphone",
        title = "交易提醒",
        text = "你有一笔52.00元的支出，点击领取9个支付宝积分。",
        postTime = 1_700_000_001_000L,
        notificationKey = "0|com.eg.android.AlipayGphone|2|tag|1000",
    )

    private val chat = RawPaymentSignal(
        packageName = "com.tencent.mm",
        title = "张三",
        text = "[2条]张三: 我已支付¥20.00",
        postTime = 1_700_000_002_000L,
    )

    private fun newCollector(name: String) =
        SampleCollector(storageDir = tempFolder.newFolder(name), clock = { 1_700_000_000_000L })

    @Test
    fun `采样模式开着时正式识别照常进行，并额外保存一份脱敏样本`() {
        val collector = newCollector("sampling-on")
        val formal = mutableListOf<RawPaymentSignal>()
        val pipeline = PaymentNotificationPipeline(
            isSamplingModeEnabled = { true },
            sampleCollector = collector,
            onFormalSignal = { signal, _ -> formal += signal },
        )

        val result = pipeline.processSignal(payment)

        assertTrue(result.decision.accepted)
        assertEquals("采样开着也必须交给正式识别", 1, formal.size)
        assertEquals(payment, formal.single())
        assertNotNull(result.recordedSampleId)
        assertEquals(1, collector.listSamples().size)
    }

    @Test
    fun `采样模式关闭时同样进入正式识别且不落盘`() {
        val dir = tempFolder.newFolder("sampling-off")
        val collector = SampleCollector(storageDir = dir, clock = { 1_700_000_000_000L })
        val formal = mutableListOf<RawPaymentSignal>()
        val pipeline = PaymentNotificationPipeline(
            isSamplingModeEnabled = { false },
            sampleCollector = collector,
            onFormalSignal = { signal, _ -> formal += signal },
        )

        val result = pipeline.processSignal(payment)

        assertEquals(1, formal.size)
        assertNull(result.recordedSampleId)
        assertFalse(File(dir, SampleCollector.STORE_FILE_NAME).exists())
    }

    @Test
    fun `正式识别先于采样落盘执行，采样写盘出问题也不会拖累识别`() {
        val collector = newCollector("order")
        var samplesWhenFormalCalled = -1
        val pipeline = PaymentNotificationPipeline(
            isSamplingModeEnabled = { true },
            sampleCollector = collector,
            onFormalSignal = { _, _ -> samplesWhenFormalCalled = collector.listSamples().size },
        )

        pipeline.processSignal(payment)

        assertEquals("正式识别回调发生时样本还没有写盘", 0, samplesWhenFormalCalled)
    }

    @Test
    fun `支付宝带点击领取尾巴的真实动账通知在采样开关两种状态下都会进入正式识别`() {
        listOf(true, false).forEach { sampling ->
            val formal = mutableListOf<NotificationSourceCategory>()
            val pipeline = PaymentNotificationPipeline(
                isSamplingModeEnabled = { sampling },
                sampleCollector = newCollector("alipay-$sampling"),
                onFormalSignal = { _, category -> formal += category },
            )
            pipeline.processSignal(alipayWithPromoTail)
            assertEquals(listOf(NotificationSourceCategory.ALIPAY), formal)
        }
    }

    @Test
    fun `被预过滤拒绝或非白名单的通知既不进入正式识别也不落盘`() {
        val collector = newCollector("rejected")
        var formalCalls = 0
        val pipeline = PaymentNotificationPipeline(
            isSamplingModeEnabled = { true },
            sampleCollector = collector,
            onFormalSignal = { _, _ -> formalCalls++ },
        )

        val chatResult = pipeline.processSignal(chat)
        val strangerResult = pipeline.processSignal(payment.copy(packageName = "com.example.other"))

        assertFalse(chatResult.decision.accepted)
        assertEquals(PrefilterRejectionReason.NOT_WHITELISTED, strangerResult.decision.rejectionReason)
        assertEquals(0, formalCalls)
        assertTrue(collector.listSamples().isEmpty())
    }

    @Test
    fun `诊断只统计白名单通知，并按原因分类记录预过滤拒绝`() {
        var now = 1_700_000_000_000L
        val diagnostics = SensingDiagnostics(clock = { now }, zone = { java.time.ZoneOffset.UTC })
        val pipeline = PaymentNotificationPipeline(
            isSamplingModeEnabled = { false },
            sampleCollector = newCollector("diag"),
            onFormalSignal = { _, _ -> },
            diagnostics = diagnostics,
        )

        pipeline.processSignal(payment.copy(packageName = "com.example.other")) // 非白名单：不计入
        now += 1_000
        pipeline.processSignal(chat) // 微信聊天：计入收到 + 拒绝
        now += 1_000
        pipeline.processSignal(payment) // 合法：计入收到

        val snapshot = diagnostics.snapshot.value
        assertEquals(2, snapshot.today.received)
        assertEquals(mapOf(PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE to 1), snapshot.today.prefilterRejected)
        assertEquals(now, snapshot.lastReceivedAt)
        assertEquals(NotificationSourceCategory.WECHAT, snapshot.lastReceivedCategory)
    }
}
