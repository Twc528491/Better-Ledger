package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.PrefilterRejectionReason
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import io.github.twc528491.betterledger.domain.sensing.SampleSanitizer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SampleCollectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = false }

    private fun sampleSignal(
        index: Int,
        pkg: String = "com.tencent.mm",
        title: String = "微信支付",
        text: String = "已支付¥${index}.50，商户：星巴克",
        postTime: Long = 1_700_000_000_000L + index * 1000L,
    ) = RawPaymentSignal(
        packageName = pkg,
        channelId = "payment_channel",
        title = title,
        text = text,
        postTime = postTime,
        notificationKey = "0|$pkg|$index|wxid_private_$index|1000",
    )

    @Test
    fun `超过 7 天的样本自动过期清理，刚好 7 天内保留`() {
        val dir = tempFolder.newFolder("retention")
        val dayMs = 24L * 60L * 60L * 1000L
        var now = 1_700_000_000_000L
        var nextId = 0

        val collector = SampleCollector(
            storageDir = dir,
            clock = { now },
            idGenerator = { "s-${++nextId}" },
        )

        // t = 0 写入 s-1
        collector.record(sampleSignal(1), NotificationSourceCategory.WECHAT)
        // t = 1ms 写入 s-2
        now += 1L
        collector.record(sampleSignal(2), NotificationSourceCategory.WECHAT)

        // 推进到 t = 7天整：s-1 刚好 7 天整，s-2 差 1ms 满 7 天，均应保留
        now = 1_700_000_000_000L + 7L * dayMs
        assertEquals(listOf("s-2", "s-1"), collector.listSamples().map { it.id })

        // 再推进 1ms：s-1 超过 7 天应自动清理，s-2 刚好 7 天整仍保留
        now += 1L
        val remaining = collector.listSamples()
        assertEquals(listOf("s-2"), remaining.map { it.id })
        assertEquals(listOf("s-2"), collector.samples.value.map { it.id })

        // 重新从磁盘加载同样不包含已过期样本
        val reloaded = SampleCollector(storageDir = dir, clock = { now })
        assertEquals(listOf("s-2"), reloaded.listSamples().map { it.id })

        // 再推进 1 天使 s-2 过期后直接调用 exportSanitizedJson，确认裁剪结果同步落盘
        now += dayMs
        val exportedAfterExpiry = reloaded.exportSanitizedJson(listOf("s-2"))
        val parsedEmpty = json.decodeFromString<SanitizedSampleExport>(exportedAfterExpiry)
        assertEquals(0, parsedEmpty.sampleCount)
        assertTrue(File(dir, SampleCollector.STORE_FILE_NAME).readText().contains("\"samples\":[]"))
    }

    @Test
    fun `样本总数超过 200 条时仅保留最新的 200 条`() {
        val dir = tempFolder.newFolder("cap200")
        var now = 1_700_000_000_000L
        var seq = 0
        val collector = SampleCollector(
            storageDir = dir,
            clock = { now },
            idGenerator = { "id-${++seq}" },
        )

        repeat(215) { i ->
            now += 100L
            collector.record(sampleSignal(i + 1), NotificationSourceCategory.WECHAT)
        }

        val list = collector.listSamples()
        assertEquals(SampleCollector.MAX_SAMPLE_COUNT, list.size)
        assertEquals("id-215", list.first().id)
        assertEquals("id-16", list.last().id)
        assertFalse(list.any { it.id == "id-1" || it.id == "id-15" })
    }

    @Test
    fun `按用户勾选 ID 导出脱敏 JSON，掩码敏感字段且保留金额与商户`() {
        val dir = tempFolder.newFolder("export")
        val now = 1_700_000_000_000L
        var seq = 0
        val collector = SampleCollector(
            storageDir = dir,
            clock = { now + seq * 1000L },
            idGenerator = { "sample-${++seq}" },
        )

        val first = collector.record(
            sampleSignal(
                index = 1,
                pkg = "com.android.mms",
                title = "95555",
                text = "【招商银行】卡号6222021234567891234消费人民币68.00元，商户：全家便利店，收款人：张三，手机13812345678，订单号20261212000199887766",
            ),
            NotificationSourceCategory.SMS,
        )
        val second = collector.record(
            sampleSignal(
                index = 2,
                pkg = "com.eg.android.AlipayGphone",
                title = "支付宝付款成功",
                text = "您已向瑞幸咖啡付款29.90元，订单号2026121222001488776655443322",
            ),
            NotificationSourceCategory.ALIPAY,
        )
        collector.record(
            sampleSignal(index = 3, title = "微信支付", text = "已支付¥12.00，商户：便利蜂"),
            NotificationSourceCategory.WECHAT,
        )

        val exportedRaw = collector.exportSanitizedJson(
            selectedIds = listOf(first.id, second.id),
            appVersion = "0.7.0-beta.1",
        )
        val parsed = json.decodeFromString<SanitizedSampleExport>(exportedRaw)

        assertTrue(parsed.sanitized)
        assertEquals("0.7.0-beta.1", parsed.appVersion)
        assertEquals(2, parsed.sampleCount)
        assertEquals(setOf(first.id, second.id), parsed.samples.map { it.id }.toSet())

        // 校验敏感信息未出现在导出的 JSON 字符串中
        assertFalse(exportedRaw.contains("622202123456789"))
        assertFalse(exportedRaw.contains("13812345678"))
        assertFalse(exportedRaw.contains("张三"))
        assertFalse(exportedRaw.contains("20261212000199887766"))
        assertFalse(exportedRaw.contains("2026121222001488776655443322"))
        assertFalse(exportedRaw.contains("wxid_private"))

        // 校验脱敏占位符、卡尾号 4 位、金额与商户保留
        assertTrue(exportedRaw.contains("****1234"))
        assertTrue(exportedRaw.contains(SampleSanitizer.MASK_PHONE))
        assertTrue(exportedRaw.contains(SampleSanitizer.MASK_NAME))
        assertTrue(exportedRaw.contains(SampleSanitizer.MASK_ORDER_ID))
        assertTrue(exportedRaw.contains("68.00元"))
        assertTrue(exportedRaw.contains("全家便利店"))
        assertTrue(exportedRaw.contains("29.90元"))
        assertTrue(exportedRaw.contains("瑞幸咖啡"))
    }

    @Test
    fun `支持单条删除、一键清空与损坏文件自愈`() {
        val dir = tempFolder.newFolder("crud")
        var seq = 0
        val collector = SampleCollector(
            storageDir = dir,
            clock = { 1_700_000_000_000L + seq * 100L },
            idGenerator = { "item-${++seq}" },
        )

        val s1 = collector.record(sampleSignal(1), NotificationSourceCategory.WECHAT)
        val s2 = collector.record(sampleSignal(2), NotificationSourceCategory.WECHAT)
        assertEquals(2, collector.listSamples().size)

        assertTrue(collector.deleteById(s1.id))
        assertFalse(collector.deleteById("non-existent"))
        assertEquals(listOf(s2.id), collector.listSamples().map { it.id })

        collector.clearAll()
        assertTrue(collector.listSamples().isEmpty())
        assertTrue(collector.samples.value.isEmpty())
        assertFalse(File(dir, SampleCollector.STORE_FILE_NAME).exists())

        // 模拟磁盘文件损坏后可安全恢复为空列表
        File(dir, SampleCollector.STORE_FILE_NAME).writeText("{corrupted-json")
        val recovered = SampleCollector(storageDir = dir, clock = { 1_700_000_000_000L })
        assertTrue(recovered.listSamples().isEmpty())
    }

    @Test
    fun `核心管线在正式模式下绝不落盘，在采样模式下仅记录通过预过滤的动账样本`() {
        val dir = tempFolder.newFolder("pipeline")
        val collector = SampleCollector(storageDir = dir, clock = { 1_700_000_000_000L })
        var samplingEnabled = false
        val formalReceived = mutableListOf<RawPaymentSignal>()

        val pipeline = PaymentNotificationPipeline(
            isSamplingModeEnabled = { samplingEnabled },
            sampleCollector = collector,
            onFormalSignal = { sig, _ -> formalReceived += sig },
        )

        val validWeChat = sampleSignal(1, title = "微信支付", text = "已支付¥25.00，收款方：星巴克")
        val spoofedChat = sampleSignal(2, title = "微信支付", text = "今晚一起吃饭吗？带2瓶水")
        val untrusted = sampleSignal(3, pkg = "com.example.other", title = "微信支付", text = "已支付¥25.00")

        // 正式模式（默认关闭采样）：不落盘，合法信号进入 formal 回调
        val formalRes = pipeline.processSignal(validWeChat)
        assertTrue(formalRes.decision.accepted)
        assertFalse(formalRes.samplingModeEnabled)
        assertNull(formalRes.recordedSampleId)
        assertTrue(collector.listSamples().isEmpty())
        assertFalse(File(dir, SampleCollector.STORE_FILE_NAME).exists())
        assertEquals(1, formalReceived.size)

        // 开启采样模式：非白名单与伪装聊天丢弃，仅合法动账落盘
        samplingEnabled = true
        val untrustedRes = pipeline.processSignal(untrusted)
        assertFalse(untrustedRes.decision.accepted)
        assertEquals(PrefilterRejectionReason.NOT_WHITELISTED, untrustedRes.decision.rejectionReason)
        assertNull(untrustedRes.recordedSampleId)

        val spoofRes = pipeline.processSignal(spoofedChat)
        assertFalse(spoofRes.decision.accepted)
        assertNull(spoofRes.recordedSampleId)

        val sampledRes = pipeline.processSignal(validWeChat)
        assertTrue(sampledRes.decision.accepted)
        assertTrue(sampledRes.samplingModeEnabled)
        assertNotNull(sampledRes.recordedSampleId)
        assertEquals(1, collector.listSamples().size)
        assertEquals(sampledRes.recordedSampleId, collector.listSamples().single().id)
    }
}
