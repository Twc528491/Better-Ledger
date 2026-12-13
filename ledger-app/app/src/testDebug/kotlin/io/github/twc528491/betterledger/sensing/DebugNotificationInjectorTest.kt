package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.PaymentEventFlag
import io.github.twc528491.betterledger.domain.sensing.PaymentEventMatcher
import io.github.twc528491.betterledger.domain.sensing.PaymentMatchAction
import io.github.twc528491.betterledger.domain.sensing.PaymentParser
import io.github.twc528491.betterledger.domain.sensing.RecentPaymentCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DebugNotificationInjectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `预置调试套件完整走通白名单、三重预过滤、脱敏与采样开关`() {
        val dir = tempFolder.newFolder("debug-injector")
        val now = 1_700_000_000_000L
        val collector = SampleCollector(storageDir = dir, clock = { now })
        var samplingEnabled = false
        val pipeline = PaymentNotificationPipeline(
            isSamplingModeEnabled = { samplingEnabled },
            sampleCollector = collector,
        )

        // 1. 正式模式下所有预置用例均不落盘
        DebugNotificationInjector.DebugPreset.entries.forEach { preset ->
            val result = DebugNotificationInjector.injectPresetWithPipeline(pipeline, preset, now)
            assertEquals("Preset $preset accepted mismatch", preset.expectedAccepted, result.decision.accepted)
            assertNull("Formal mode must not persist sample for $preset", result.recordedSampleId)
        }
        assertTrue(collector.listSamples().isEmpty())

        // 2. 采样模式下仅预期动账用例落盘，伪装聊天、验证码与非白名单全部拦截
        samplingEnabled = true
        val expectedRecordedCount = DebugNotificationInjector.DebugPreset.entries.count { it.expectedAccepted }
        DebugNotificationInjector.DebugPreset.entries.forEachIndexed { idx, preset ->
            val result = DebugNotificationInjector.injectPresetWithPipeline(pipeline, preset, now + idx * 1000L)
            assertEquals("Preset $preset accepted mismatch", preset.expectedAccepted, result.decision.accepted)
            if (preset.expectedAccepted) {
                assertNotNull("Expected sample recorded for $preset", result.recordedSampleId)
            } else {
                assertNull("Expected no sample recorded for $preset", result.recordedSampleId)
            }
        }

        val samples = collector.listSamples()
        assertEquals(expectedRecordedCount, samples.size)

        // 导出 JSON 验证全部脱敏生效
        val exported = collector.exportSanitizedJson(samples.map { it.id }, appVersion = "0.7.0-beta.1-debug")
        assertFalse(exported.contains("13812345678"))
        assertFalse(exported.contains("622202123456789"))
        assertFalse(exported.contains("42000020261212998877665544"))
        assertTrue(exported.contains("****1234"))
        assertTrue(exported.contains("星巴克"))
        assertTrue(exported.contains("瑞幸咖啡"))
        assertTrue(exported.contains("全家便利店"))
    }

    @Test
    fun `阶段 3 调试场景可稳定解析并触发预期匹配动作`() {
        val now = 1_750_000_000_000L
        val parser = PaymentParser.Default
        val matcher = PaymentEventMatcher()

        // 1. 常规消费
        val regularEvents = DebugNotificationInjector
            .buildScenarioSignals(DebugNotificationInjector.DebugScenario.REGULAR_EXPENSE, now)
            .mapNotNull { parser.parseOrNull(it) }
        assertEquals(1, regularEvents.size)
        assertEquals(TransactionType.EXPENSE, regularEvents.first().type)
        assertEquals(3250L, regularEvents.first().amount)
        assertEquals("星巴克", regularEvents.first().cleanedMerchant)

        // 2. 疑似重复对
        val dupEvents = DebugNotificationInjector
            .buildScenarioSignals(DebugNotificationInjector.DebugScenario.SUSPECTED_DUPLICATE_PAIR, now)
            .mapNotNull { parser.parseOrNull(it) }
        assertEquals(2, dupEvents.size)
        val firstCandidate = RecentPaymentCandidate.fromEvent("p1", dupEvents[0])
        val dupDecision = matcher.evaluate(dupEvents[1], listOf(firstCandidate))
        assertEquals(PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE, dupDecision.action)
        assertTrue(PaymentEventFlag.SUSPECTED_DUPLICATE in dupDecision.flags)

        // 3. 微信 + 银行短信跨源合并对
        val crossEvents = DebugNotificationInjector
            .buildScenarioSignals(DebugNotificationInjector.DebugScenario.CROSS_SOURCE_MERGE_PAIR, now)
            .mapNotNull { parser.parseOrNull(it) }
        assertEquals(2, crossEvents.size)
        val wxCandidate = RecentPaymentCandidate.fromEvent("p-wx", crossEvents[0])
        val crossDecision = matcher.evaluate(crossEvents[1], listOf(wxCandidate))
        assertEquals(PaymentMatchAction.MERGE_CROSS_SOURCE, crossDecision.action)
        assertTrue(PaymentEventFlag.CROSS_SOURCE_MERGED in crossDecision.flags)
        assertEquals("1234", crossDecision.mergeSuggestion?.mergedCardLast4)
        assertEquals("全家便利店", crossDecision.mergeSuggestion?.mergedCleanedMerchant)

        // 4. 提现转账
        val transferEvents = DebugNotificationInjector
            .buildScenarioSignals(DebugNotificationInjector.DebugScenario.WITHDRAWAL_TRANSFER, now)
            .mapNotNull { parser.parseOrNull(it) }
        assertEquals(1, transferEvents.size)
        assertEquals(TransactionType.TRANSFER, transferEvents.first().type)
        assertEquals(50000L, transferEvents.first().amount)

        // 5. 退款提醒
        val refundEvents = DebugNotificationInjector
            .buildScenarioSignals(DebugNotificationInjector.DebugScenario.REFUND, now)
            .mapNotNull { parser.parseOrNull(it) }
        assertEquals(1, refundEvents.size)
        assertTrue(refundEvents.first().isRefund)
        assertEquals(2990L, refundEvents.first().amount)

        // 6. 早于账户起始时间的历史消费（30 天前）
        val earlyEvents = DebugNotificationInjector
            .buildScenarioSignals(DebugNotificationInjector.DebugScenario.EARLY_TIME_EXPENSE, now)
            .mapNotNull { parser.parseOrNull(it) }
        assertEquals(1, earlyEvents.size)
        assertTrue(earlyEvents.first().occurredAt < now - 25L * 24L * 60L * 60L * 1000L)
        assertEquals(5200L, earlyEvents.first().amount)
    }
}
