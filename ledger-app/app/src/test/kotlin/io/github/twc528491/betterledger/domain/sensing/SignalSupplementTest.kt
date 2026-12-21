package io.github.twc528491.betterledger.domain.sensing

import io.github.twc528491.betterledger.domain.model.TransactionType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 通知其余文字字段（多行文本、消息列表、摘要）只在正文说不清楚时补充，且同样受白名单、预过滤与聊天伪装检查约束。 */
class SignalSupplementTest {

    private fun wechat(title: String?, text: String?, vararg lines: String) = signal("com.tencent.mm", title, text, *lines)

    private fun signal(pkg: String, title: String?, text: String?, vararg lines: String) = RawPaymentSignal(
        packageName = pkg, title = title, text = text, postTime = 1_700_000_000_000L,
        notificationKey = "0|$pkg|1|tag|1000", extraLines = lines.toList(),
    )

    private fun parsed(signal: RawPaymentSignal): ParsedPaymentEvent? = PaymentParser.Default.parseOrNull(signal)

    private fun rejection(signal: RawPaymentSignal) = SamplePrefilter.evaluate(signal).rejectionReason

    @Test
    fun `正文没有商户名时从其余文字补上商户`() {
        val event = parsed(wechat("微信支付", "已支付¥22.00", "已支付¥22.00", "收款方：某某面馆"))!!
        assertEquals(2_200L, event.amount)
        assertEquals("某某面馆", event.cleanedMerchant)
        assertEquals(TransactionType.EXPENSE, event.type)
        // 没有补充内容时与原来一致
        assertNull(parsed(wechat("微信支付", "已支付¥22.00"))!!.cleanedMerchant)
        assertNull(parsed(wechat("微信支付", "已支付¥22.00", "感谢使用"))!!.cleanedMerchant)
    }

    @Test
    fun `正文是折叠提示或为空时可由其余文字识别`() {
        val collapsed = wechat("微信支付", "你收到一条新消息", "微信支付: 已支付¥18.50")
        assertTrue(SamplePrefilter.evaluate(collapsed).accepted)
        assertEquals(1_850L, parsed(collapsed)!!.amount)

        val empty = wechat("微信", null, "微信支付: 已支付¥18.50")
        assertEquals(1_850L, parsed(empty)!!.amount)
    }

    @Test
    fun `出现与正文不同的金额时整体放弃补充`() {
        val event = parsed(wechat("微信支付", "已支付¥22.00", "已支付¥9.90，收款方：另一家店"))!!
        assertEquals(2_200L, event.amount)
        assertNull(event.cleanedMerchant)

        // 正文没有金额，而其余文字里有两笔：不猜
        assertEquals(
            PrefilterRejectionReason.MISSING_AMOUNT,
            rejection(wechat("微信支付", "2条新消息", "微信支付: 已支付¥5.00", "微信支付: 已支付¥22.00")),
        )
        assertNull(parsed(wechat("微信支付", "2条新消息", "微信支付: 已支付¥5.00", "微信支付: 已支付¥22.00")))
    }

    @Test
    fun `补充内容不能改变已识别付款的方向`() {
        val event = parsed(wechat("微信支付", "已支付¥22.00", "收款方：某某面馆 退款说明"))!!
        assertEquals(TransactionType.EXPENSE, event.type)
        assertFalse(event.isRefund)
        assertNull(event.cleanedMerchant)
    }

    @Test
    fun `微信聊天形态的行被丢弃，伪装来源不会因此通过`() {
        assertNull(parsed(wechat("微信支付", "已支付¥22.00", "张三: 收款方：假商户"))!!.cleanedMerchant)
        assertEquals(
            PrefilterRejectionReason.MISSING_AMOUNT,
            rejection(wechat("微信支付", "在吗", "张三: 我已支付¥20.00", "[2条]李四: 付款¥30.00")),
        )
        // 普通联系人 / 群的通知：正文与其余文字都不算支付来源
        listOf(
            wechat("张三", "在吗", "微信支付: 已支付¥22.00"),
            wechat("张三", null, "已支付¥22.00"),
            wechat("微信支付群", "[图片]", "已支付¥22.00"),
        ).forEach { assertNull(parsed(it)) }
        // 标题是泛称“微信”时，没有官方发送者开头的行不采用
        assertNull(parsed(wechat("微信", null, "已支付¥22.00")))
        assertNull(parsed(wechat("微信", "微信支付: 已支付¥22.00", "收款方：某某面馆"))!!.cleanedMerchant)
    }

    @Test
    fun `正文因聊天、验证码等原因被拒时不再看其余文字`() {
        assertEquals(
            PrefilterRejectionReason.WECHAT_CHAT_PATTERN,
            rejection(wechat("微信支付", "张三: 付款¥20.00", "微信支付: 已支付¥20.00")),
        )
        assertEquals(
            PrefilterRejectionReason.VERIFICATION_CODE,
            rejection(signal("com.android.mms", "95555", "验证码884210", "快捷支付消费人民币68.00元")),
        )
        assertEquals(
            PrefilterRejectionReason.NOT_WHITELISTED,
            rejection(signal("com.example.chat", "微信支付", null, "已支付¥22.00")),
        )
    }

    @Test
    fun `验证码与非动账的行单独丢弃`() {
        val sms = signal(
            "com.android.mms", "95555", "2条未读短信",
            "【某某银行】验证码884210，支付金额¥199.00",
            "【某某银行】您尾号1234储蓄卡快捷支付消费人民币68.00元，商户：某某便利店，余额3200.50元",
        )
        val event = parsed(sms)!!
        assertEquals(6_800L, event.amount)
        assertEquals("某某便利店", event.cleanedMerchant)
        assertNull(parsed(signal("com.android.mms", "95555", "1条未读短信", "账单提醒：本期应还¥1,200.00，请及时还款")))
    }

    @Test
    fun `其余文字不参与序列化也不进入脱敏样本`() {
        val signal = wechat("微信支付", "已支付¥22.00", "收款方：某某面馆")
        assertFalse(Json.encodeToString(RawPaymentSignal.serializer(), signal).contains("某某面馆"))
        assertTrue(SampleSanitizer.sanitize(signal).extraLines.isEmpty())
    }
}
