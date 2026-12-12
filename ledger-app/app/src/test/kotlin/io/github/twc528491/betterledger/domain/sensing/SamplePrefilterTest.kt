package io.github.twc528491.betterledger.domain.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SamplePrefilterTest {

    private fun signal(
        pkg: String,
        title: String? = null,
        text: String? = null,
        bigText: String? = null,
        subText: String? = null,
        notificationKey: String? = "0|$pkg|1|tag|1000",
    ) = RawPaymentSignal(
        packageName = pkg,
        channelId = "default_channel",
        title = title,
        text = text,
        bigText = bigText,
        subText = subText,
        postTime = 1_700_000_000_000L,
        notificationKey = notificationKey,
    )

    // ---------- 微信三重过滤 ----------

    @Test
    fun `微信正常支付、收款、退款与提现通知全部通过`() {
        val validCases = listOf(
            signal("com.tencent.mm", title = "微信支付", text = "已支付¥28.50，收款方星巴克"),
            signal("com.tencent.mm", title = "微信支付", text = "微信支付凭证：付款金额￥128.00（已用立减金¥2.00）"),
            signal("com.tencent.mm", title = "微信收款助手", text = "二维码收款到账12.50元"),
            signal("com.tencent.mm", title = "微信服务通知", text = "扣费成功，消费金额 19.90"),
            signal("com.tencent.mm", title = "服务通知", bigText = "退款通知：您的订单已退回 USD 9.99"),
            signal("com.tencent.mm", title = "微信支付", text = "零钱提现到账 RMB 500"),
            signal("com.tencent.mm", title = "WeChat Pay", text = "Payment successful $15.20"),
        )
        validCases.forEach { s ->
            val decision = SamplePrefilter.evaluate(s)
            assertTrue("Expected accepted: $s, got $decision", decision.accepted)
            assertEquals(NotificationSourceCategory.WECHAT, decision.category)
            assertNull(decision.rejectionReason)
        }
    }

    @Test
    fun `好友或群改名微信支付发普通聊天或带单数字聊天全部被拦截`() {
        val spoofedCases = listOf(
            // 普通聊天
            signal("com.tencent.mm", title = "微信支付", text = "今晚吃什么？"),
            signal("com.tencent.mm", title = "微信支付", text = "在吗，帮我看个东西"),
            // 带单数字的聊天（无货币符号/单位且非规范两位小数）
            signal("com.tencent.mm", title = "微信支付", text = "帮我带2瓶水"),
            signal("com.tencent.mm", title = "微信支付", text = "今天付款1次"),
            signal("com.tencent.mm", title = "微信支付", text = "刚转账5"),
            signal("com.tencent.mm", title = "微信支付", text = "晚上8点去消费"),
            signal("com.tencent.mm", title = "微信支付", text = "发了3个红包封面"),
            // 带规范小数但无动账关键词（验证标题「微信支付」不会被误算作动账关键词）
            signal("com.tencent.mm", title = "微信支付", text = "今天跑步跑了 5.20 公里"),
            signal("com.tencent.mm", title = "微信支付", text = "微信支付: 今晚28.50见"),
            // 伪装群名带人数括号或其他后缀
            signal("com.tencent.mm", title = "微信支付(5)", text = "已支付¥28.50"),
            signal("com.tencent.mm", title = "微信支付交流群", text = "已支付¥28.50"),
            // 群名改成「微信支付」，群成员发言提到金额与付款
            signal("com.tencent.mm", title = "微信支付", text = "[2条]张三: 刚付款¥28.50"),
            signal("com.tencent.mm", title = "微信支付", text = "小明: 消费¥35.00"),
            // 明显聊天行为标记
            signal("com.tencent.mm", title = "微信支付", text = "[图片] 付款¥20.00"),
            signal("com.tencent.mm", title = "微信支付", text = "@所有人 记得付款¥50.00"),
            signal("com.tencent.mm", title = "微信支付", text = "撤回了一条消息"),
            // 普通好友聊天
            signal("com.tencent.mm", title = "张三", text = "我已支付¥30.00"),
        )
        spoofedCases.forEach { s ->
            val decision = SamplePrefilter.evaluate(s)
            assertFalse("Expected rejected spoofed chat: $s", decision.accepted)
            assertEquals(NotificationSourceCategory.WECHAT, decision.category)
        }
    }

    @Test
    fun `微信非动账服务通知与扣款失败被拦截`() {
        val notices = listOf(
            signal("com.tencent.mm", title = "微信支付", text = "您的11月账单已生成，消费总计¥3200.00"),
            signal("com.tencent.mm", title = "微信支付", text = "扣款失败：余额不足，金额¥28.50"),
            signal("com.tencent.mm", title = "微信支付", text = "优惠券即将过期：满30元减5元，点击领取"),
        )
        notices.forEach { s ->
            val decision = SamplePrefilter.evaluate(s)
            assertFalse("Expected rejected non-transaction notice: $s", decision.accepted)
            assertEquals(PrefilterRejectionReason.NON_TRANSACTION_NOTICE, decision.rejectionReason)
        }
    }

    // ---------- 短信与银行过滤 ----------

    @Test
    fun `短信验证码即便含金额与支付字样也必须被拦截`() {
        val otpCases = listOf(
            signal("com.android.mms", title = "95555", text = "【招商银行】验证码884210，您正在进行金额¥199.00的快捷支付，请勿泄露。"),
            signal("com.miui.mms", title = "95588", text = "【工商银行】您的动态码为 512093，用于尾号1234消费50.00元校验。"),
            signal("com.google.android.apps.messaging", title = "Bank", text = "Your OTP is 482910 for payment of USD 25.00."),
            signal("com.huawei.mms", title = "Bank", text = "Verification code: 990122 for $18.50 purchase."),
            signal("cmb.pb", title = "招商银行", text = "短信校验码 663210，支付金额¥88.00"),
        )
        otpCases.forEach { s ->
            val decision = SamplePrefilter.evaluate(s)
            assertFalse("Expected OTP rejected: $s", decision.accepted)
            assertEquals(PrefilterRejectionReason.VERIFICATION_CODE, decision.rejectionReason)
        }
    }

    @Test
    fun `银行动账短信与银行 App 通知正常通过`() {
        val bankCases = listOf(
            signal(
                "com.android.mms",
                title = "95555",
                text = "【招商银行】您尾号1234储蓄卡于12月12日消费人民币68.00元，商户：全家便利店，可用余额3200.50元。",
            ),
            signal(
                "com.google.android.apps.messaging",
                title = "95588",
                text = "您尾号8888银行卡12日支出(微信支付)28.50元，余额1000.00元【工商银行】",
            ),
            signal(
                "cmb.pb",
                title = "动账通知",
                text = "您尾号8899借记卡快捷支付扣款¥128.00",
            ),
            signal(
                "com.icbc",
                title = "工行交易提醒",
                text = "尾号4321收入转账 5000.00元",
            ),
        )
        bankCases.forEach { s ->
            val decision = SamplePrefilter.evaluate(s)
            assertTrue("Expected bank/SMS transaction accepted: $s, got $decision", decision.accepted)
        }
    }

    @Test
    fun `缺少金额或缺少动账关键词的短信与支付宝通知被拦截`() {
        val missingAmount = signal("com.android.mms", title = "95555", text = "【招商银行】您尾号1234卡片今日消费成功，感谢使用。")
        assertEquals(PrefilterRejectionReason.MISSING_AMOUNT, SamplePrefilter.evaluate(missingAmount).rejectionReason)

        val missingKeyword = signal("com.android.mms", title = "10086", text = "【中国移动】您本月话费套餐包含 50.00 元流量包。")
        assertEquals(PrefilterRejectionReason.MISSING_TRANSACTION_KEYWORD, SamplePrefilter.evaluate(missingKeyword).rejectionReason)

        // 支付宝品牌名自带「支付」二字，但非动账消息不应误判
        val alipayNoise = signal("com.eg.android.AlipayGphone", title = "支付宝", text = "你的蚂蚁森林今天收取了 18.50g 绿色能量")
        assertFalse(SamplePrefilter.evaluate(alipayNoise).accepted)
        assertEquals(PrefilterRejectionReason.MISSING_TRANSACTION_KEYWORD, SamplePrefilter.evaluate(alipayNoise).rejectionReason)
    }

    @Test
    fun `支付宝与云闪付真实动账通过且非白名单包名被拦截`() {
        val alipay = signal("com.eg.android.AlipayGphone", title = "支付宝付款成功", text = "您已向瑞幸咖啡付款29.90元")
        assertTrue(SamplePrefilter.evaluate(alipay).accepted)
        assertEquals(NotificationSourceCategory.ALIPAY, SamplePrefilter.evaluate(alipay).category)

        val unionpay = signal("com.unionpay", title = "云闪付动账提醒", text = "尾号5678消费CNY 45.00")
        assertTrue(SamplePrefilter.evaluate(unionpay).accepted)
        assertEquals(NotificationSourceCategory.UNIONPAY, SamplePrefilter.evaluate(unionpay).category)

        val untrusted = signal("com.example.fake", title = "微信支付", text = "已支付¥99.00")
        val decision = SamplePrefilter.evaluate(untrusted)
        assertFalse(decision.accepted)
        assertEquals(PrefilterRejectionReason.NOT_WHITELISTED, decision.rejectionReason)
    }

    // ---------- 脱敏规则 ----------

    @Test
    fun `脱敏规则掩码手机号、人名、长订单号并仅保留银行卡后四位`() {
        val raw = "尊敬的张三先生，您卡号6222021234567891234储蓄卡向收款方：星巴克（静安店）付款¥38.50，" +
            "收款人：李四，联系电话13812345678，邮箱alice@example.com，订单号42000020261212998877665544"

        val sanitized = SampleSanitizer.sanitizeText(raw)!!

        // 敏感信息全部掩码
        assertFalse(sanitized.contains("张三"))
        assertFalse(sanitized.contains("李四"))
        assertFalse(sanitized.contains("622202123456789"))
        assertFalse(sanitized.contains("13812345678"))
        assertFalse(sanitized.contains("alice@example.com"))
        assertFalse(sanitized.contains("42000020261212998877665544"))

        // 占位符与银行卡后 4 位正确
        assertTrue(sanitized.contains("尊敬的${SampleSanitizer.MASK_NAME}"))
        assertTrue(sanitized.contains("卡号****1234"))
        assertTrue(sanitized.contains("收款人：${SampleSanitizer.MASK_NAME}"))
        assertTrue(sanitized.contains(SampleSanitizer.MASK_PHONE))
        assertTrue(sanitized.contains(SampleSanitizer.MASK_EMAIL))
        assertTrue(sanitized.contains("订单号${SampleSanitizer.MASK_ORDER_ID}"))

        // 保留金额、币种、商户名供阶段 3 编写解析规则
        assertTrue(sanitized.contains("¥38.50"))
        assertTrue(sanitized.contains("星巴克（静安店）"))

        // 幂等性验证：二次脱敏结果完全一致
        assertEquals(sanitized, SampleSanitizer.sanitizeText(sanitized))
    }

    @Test
    fun `脱敏规则区分银行卡号、身份证号、已有尾号与客服短号`() {
        val raw = "尊敬的招商银行客户，您6222 0212 3456 7891 234与尾号8899卡消费CNY 120.00，" +
            "证件310101199001011234，好友王小明向你转账，客服95555，流水WX20261212998877"
        val sanitized = SampleSanitizer.sanitizeText(raw)!!

        assertTrue(sanitized.contains("尊敬的招商银行客户"))
        assertTrue(sanitized.contains("****1234"))
        assertFalse(sanitized.contains("6222 0212"))
        assertTrue(sanitized.contains("尾号8899"))
        assertTrue(sanitized.contains("CNY 120.00"))
        assertTrue(sanitized.contains("95555"))
        assertTrue(sanitized.contains(SampleSanitizer.MASK_ID_NUMBER))
        assertFalse(sanitized.contains("310101199001011234"))
        assertTrue(sanitized.contains("好友${SampleSanitizer.MASK_NAME}向你转账"))
        assertFalse(sanitized.contains("王小明"))
        assertTrue(sanitized.contains(SampleSanitizer.MASK_ORDER_ID))
        assertFalse(sanitized.contains("WX20261212998877"))
    }

    @Test
    fun `整条信号脱敏会清除 notificationKey`() {
        val raw = signal(
            pkg = "com.tencent.mm",
            title = "微信支付",
            text = "已支付¥18.00，联系电话13912345678",
            notificationKey = "0|com.tencent.mm|99|wxid_secret_12345|10086",
        )
        val sanitized = SampleSanitizer.sanitize(raw)

        assertNull(sanitized.notificationKey)
        assertEquals("com.tencent.mm", sanitized.packageName)
        assertTrue(sanitized.text!!.contains(SampleSanitizer.MASK_PHONE))
        assertTrue(sanitized.text!!.contains("¥18.00"))
    }
}
