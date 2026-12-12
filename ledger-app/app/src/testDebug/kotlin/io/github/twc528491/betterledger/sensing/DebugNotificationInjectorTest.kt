package io.github.twc528491.betterledger.sensing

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
}
