package io.github.twc528491.betterledger.domain.sensing

import io.github.twc528491.betterledger.domain.model.TransactionType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentParserTest {

    @Serializable
    private data class FixtureExpected(
        val parsed: Boolean,
        val type: String? = null,
        val amount: Long? = null,
        val currency: String? = null,
        val channelKey: String? = null,
        val targetChannelKey: String? = null,
        val cardLast4: String? = null,
        val cleanedMerchant: String? = null,
        val patternKey: String? = null,
        val isRefund: Boolean? = null,
    )

    @Serializable
    private data class PaymentFixture(
        val id: String,
        val description: String,
        val signal: RawPaymentSignal,
        val expected: FixtureExpected,
    )

    private val json = Json { ignoreUnknownKeys = false }
    private val parser = PaymentParser.Default

    private fun signal(
        pkg: String,
        title: String? = null,
        text: String? = null,
        bigText: String? = null,
        subText: String? = null,
        postTime: Long = 1_734_000_000_000L,
        notificationKey: String? = "0|$pkg|1|tag|1000",
    ) = RawPaymentSignal(
        packageName = pkg,
        title = title,
        text = text,
        bigText = bigText,
        subText = subText,
        postTime = postTime,
        notificationKey = notificationKey,
    )

    @Test
    fun `标准测试集 fixtures 全量回归通过`() {
        val stream = javaClass.classLoader!!.getResourceAsStream("sensing/standard_payment_fixtures.json")
        assertNotNull("Missing standard_payment_fixtures.json resource", stream)
        val rawJson = stream!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val fixtures = json.decodeFromString<List<PaymentFixture>>(rawJson)
        assertTrue("Expected >= 15 fixtures", fixtures.size >= 15)

        fixtures.forEach { fixture ->
            val result = parser.parse(fixture.signal)
            if (!fixture.expected.parsed) {
                assertTrue(
                    "Fixture ${fixture.id} (${fixture.description}) should be ignored, got $result",
                    result is PaymentParseResult.Ignored,
                )
            } else {
                assertTrue(
                    "Fixture ${fixture.id} (${fixture.description}) should parse, got $result",
                    result is PaymentParseResult.Parsed,
                )
                val event = (result as PaymentParseResult.Parsed).event
                fixture.expected.type?.let {
                    assertEquals("${fixture.id} type", TransactionType.valueOf(it), event.type)
                }
                fixture.expected.amount?.let {
                    assertEquals("${fixture.id} amount", it, event.amount)
                }
                fixture.expected.currency?.let {
                    assertEquals("${fixture.id} currency", it, event.currency)
                }
                fixture.expected.channelKey?.let {
                    assertEquals("${fixture.id} channelKey", it, event.channelKey)
                }
                fixture.expected.targetChannelKey?.let {
                    assertEquals("${fixture.id} targetChannelKey", it, event.targetChannelKey)
                }
                fixture.expected.cardLast4?.let {
                    assertEquals("${fixture.id} cardLast4", it, event.cardLast4)
                }
                if (fixture.expected.cleanedMerchant != null) {
                    assertEquals("${fixture.id} cleanedMerchant", fixture.expected.cleanedMerchant, event.cleanedMerchant)
                }
                fixture.expected.patternKey?.let {
                    assertEquals("${fixture.id} patternKey", it, event.patternKey)
                }
                fixture.expected.isRefund?.let {
                    assertEquals("${fixture.id} isRefund", it, event.isRefund)
                }
                // 验证银行代理扣款场景不会将「微信支付」误认为商户
                if (fixture.id == "icbc_sms_expense_wechat_proxy") {
                    assertNull("Generic payment channel must not pollute merchant", event.cleanedMerchant)
                    assertNull(event.rawMerchant)
                }
                assertTrue("${fixture.id} fingerprint non-blank", event.dedupFingerprint.length == 64)
            }
        }
    }

    @Test
    fun `Long 最小货币单位精确解析并规避浮点误差与多币种识别`() {
        // 典型 IEEE 754 浮点容易出错的数值：19.99、0.29、100.10、0.01、1,234,567.89
        val precisionCases = listOf(
            "已支付¥0.01，收款方测试店" to (1L to "CNY"),
            "已支付¥0.29，收款方测试店" to (29L to "CNY"),
            "已支付¥19.99，收款方测试店" to (1999L to "CNY"),
            "已支付¥100.10，收款方测试店" to (10010L to "CNY"),
            "已支付¥1,234,567.89，收款方测试店" to (123_456_789L to "CNY"),
            "Payment successful $15.20 at Coffee Shop" to (1520L to "USD"),
            "消费 HK$128.50，商户：香港麦当劳" to (12850L to "HKD"),
            "消费 EUR 42.30，商户：Paris Cafe" to (4230L to "EUR"),
            "消费 JPY 1,500，商户：Tokyo Ramen" to (150000L to "JPY"),
            "消费 3,200日元，商户：Osaka Mart" to (320000L to "JPY"),
        )

        precisionCases.forEach { (text, expected) ->
            val event = parser.parseOrNull(signal("com.tencent.mm", title = "微信支付", text = text))
            assertNotNull("Expected parsed for case", event)
            assertEquals(expected.first, event!!.amount)
            assertEquals(expected.second, event.currency)
        }
    }

    @Test
    fun `余额与立减金干扰下仍准确提取实付或交易主金额`() {
        val withCoupon = parser.parseOrNull(
            signal(
                pkg = "com.tencent.mm",
                title = "微信支付",
                text = "实付¥26.50（原价¥28.50，已优惠¥2.00），收款方瑞幸咖啡",
            ),
        )
        assertNotNull(withCoupon)
        assertEquals(2650L, withCoupon!!.amount)

        val smsBalanceFirst = parser.parseOrNull(
            signal(
                pkg = "com.android.mms",
                title = "95555",
                text = "【招商银行】您尾号1234储蓄卡可用余额8888.88元，今日消费人民币45.60元，商户：麦当劳",
            ),
        )
        assertNotNull(smsBalanceFirst)
        assertEquals(4560L, smsBalanceFirst!!.amount)
        assertEquals("麦当劳", smsBalanceFirst.cleanedMerchant)
    }

    @Test
    fun `各类转账场景准确识别为 TRANSFER 并推断源与目标渠道`() {
        // 1. 银行卡充值零钱
        val topUp = parser.parseOrNull(
            signal(
                pkg = "com.tencent.mm",
                title = "微信支付",
                text = "银行卡充值零钱成功，尾号4321充值¥200.00",
            ),
        )
        assertNotNull(topUp)
        assertEquals(TransactionType.TRANSFER, topUp!!.type)
        assertEquals("bank_card_4321", topUp.channelKey)
        assertEquals("wechat_pay", topUp.targetChannelKey)
        assertFalse(topUp.isRefund)

        // 2. 零钱通转出到零钱
        val lqtOut = parser.parseOrNull(
            signal(
                pkg = "com.tencent.mm",
                title = "微信支付",
                text = "零钱通转出成功，金额¥800.00",
            ),
        )
        assertNotNull(lqtOut)
        assertEquals(TransactionType.TRANSFER, lqtOut!!.type)
        assertEquals("wechat_lqt", lqtOut.channelKey)
        assertEquals("wechat_pay", lqtOut.targetChannelKey)

        // 3. 余额宝转出到银行卡
        val yuebaoOut = parser.parseOrNull(
            signal(
                pkg = "com.eg.android.AlipayGphone",
                title = "支付宝交易提醒",
                text = "余额宝转出到尾号6688银行卡成功，金额1500.00元",
            ),
        )
        assertNotNull(yuebaoOut)
        assertEquals(TransactionType.TRANSFER, yuebaoOut!!.type)
        assertEquals("alipay_yuebao", yuebaoOut.channelKey)
        assertEquals("bank_card_6688", yuebaoOut.targetChannelKey)

        // 4. 单卡信用卡收到还款短信（目标为该信用卡，不将其误置为转出源）
        val ccRepay = parser.parseOrNull(
            signal(
                pkg = "com.android.mms",
                title = "95555",
                text = "【招商银行】您尾号5678信用卡于12月12日收到还款3,500.00元。",
            ),
        )
        assertNotNull(ccRepay)
        assertEquals(TransactionType.TRANSFER, ccRepay!!.type)
        assertEquals("bank_cmb", ccRepay.channelKey)
        assertEquals("bank_card_5678", ccRepay.targetChannelKey)
        assertEquals("5678", ccRepay.cardLast4)

        // 5. 反例：话费充值是常规支出，绝不能误判为转账
        val phoneTopUp = parser.parseOrNull(
            signal(
                pkg = "com.eg.android.AlipayGphone",
                title = "支付宝付款成功",
                text = "您已向中国移动话费充值付款100.00元",
            ),
        )
        assertNotNull(phoneTopUp)
        assertEquals(TransactionType.EXPENSE, phoneTopUp!!.type)
        assertEquals("alipay", phoneTopUp.channelKey)
    }

    @Test
    fun `退款场景标记 isRefund 为 true 且失败退款被拦截`() {
        val refund = parser.parseOrNull(
            signal(
                pkg = "com.tencent.mm",
                title = "微信支付",
                text = "退款通知：商户：星巴克（静安店）原路退回¥35.00",
            ),
        )
        assertNotNull(refund)
        assertTrue(refund!!.isRefund)
        assertEquals(TransactionType.INCOME, refund.type)
        assertEquals(3500L, refund.amount)
        assertEquals("refund", refund.categoryHint)

        val failedRefund = parser.parse(
            signal(
                pkg = "com.tencent.mm",
                title = "微信支付",
                text = "退款失败：您的退款金额¥35.00处理失败",
            ),
        )
        assertTrue(failedRefund is PaymentParseResult.Ignored)
        assertEquals(
            ParseIgnoreReason.FAILED_TRANSACTION_NOTICE,
            (failedRefund as PaymentParseResult.Ignored).reason,
        )
    }

    @Test
    fun `商户名规范化去除平台前缀、门店后缀与门店编号并生成一致 patternKey`() {
        assertEquals("星巴克", MerchantNameNormalizer.clean("美团-星巴克（静安寺店）"))
        assertEquals("星巴克", MerchantNameNormalizer.clean("财付通-美团-星巴克 浦东分店"))
        assertEquals("Starbucks", MerchantNameNormalizer.clean("Starbucks #1234"))
        assertEquals("7-Eleven", MerchantNameNormalizer.clean("7-Eleven NO.082"))
        assertEquals("全家便利店", MerchantNameNormalizer.clean("全家便利店(人民广场店)"))
        assertNull(MerchantNameNormalizer.clean("微信支付"))
        assertNull(MerchantNameNormalizer.clean("财付通"))

        assertEquals(
            MerchantNameNormalizer.patternKey("星巴克"),
            MerchantNameNormalizer.patternKey("美团-星巴克(南京西路店)"),
        )
        assertEquals(
            MerchantNameNormalizer.patternKey("Starbucks"),
            MerchantNameNormalizer.patternKey("Starbucks #0421"),
        )
    }

    @Test
    fun `可插拔自定义规则按优先级覆盖默认规则`() {
        val customRule = object : PaymentParseRule {
            override val id: String = "custom_wechat_override"
            override val supportedCategories: Set<NotificationSourceCategory> = setOf(NotificationSourceCategory.WECHAT)
            override val priority: Int = 10

            override fun parse(signal: RawPaymentSignal, category: NotificationSourceCategory): ParsedPaymentEvent {
                return ParsedPaymentEvent(
                    amount = 4200L,
                    type = TransactionType.EXPENSE,
                    currency = "CNY",
                    channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
                    rawMerchant = "定制商户",
                    cleanedMerchant = "定制商户",
                    patternKey = "定制商户",
                    occurredAt = signal.postTime,
                    notificationKey = signal.notificationKey,
                    postTime = signal.postTime,
                    dedupFingerprint = ParsedPaymentEvent.computeDedupFingerprint(
                        sourceCategory = category,
                        channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
                        type = TransactionType.EXPENSE,
                        amount = 4200L,
                        currency = "CNY",
                        patternKey = "定制商户",
                        cardLast4 = null,
                        isRefund = false,
                    ),
                    sourceCategory = category,
                    ruleId = id,
                )
            }
        }

        val customParser = PaymentParser(rules = PaymentParser.defaultRules() + customRule)
        val parsed = customParser.parseOrNull(
            signal("com.tencent.mm", title = "微信支付", text = "已支付¥12.00，收款方默认店"),
        )
        assertNotNull(parsed)
        assertEquals("custom_wechat_override", parsed!!.ruleId)
        assertEquals(4200L, parsed.amount)
    }

    @Test
    fun `验证码、伪装聊天、非白名单包名均返回 PREFILTER_REJECTED`() {
        val otp = parser.parse(
            signal("com.android.mms", title = "95555", text = "【招商银行】验证码123456，付款¥88.00"),
        )
        assertTrue(otp is PaymentParseResult.Ignored)
        assertEquals(ParseIgnoreReason.PREFILTER_REJECTED, (otp as PaymentParseResult.Ignored).reason)
        assertEquals(PrefilterRejectionReason.VERIFICATION_CODE, otp.prefilterReason)

        val spoofed = parser.parse(
            signal("com.tencent.mm", title = "微信支付", text = "小明: 刚消费¥35.00"),
        )
        assertTrue(spoofed is PaymentParseResult.Ignored)
        assertEquals(ParseIgnoreReason.PREFILTER_REJECTED, (spoofed as PaymentParseResult.Ignored).reason)
        assertEquals(PrefilterRejectionReason.WECHAT_CHAT_PATTERN, spoofed.prefilterReason)

        val unknownPkg = parser.parse(
            signal("com.example.unknown", title = "微信支付", text = "已支付¥35.00"),
        )
        assertTrue(unknownPkg is PaymentParseResult.Ignored)
        assertEquals(PrefilterRejectionReason.NOT_WHITELISTED, (unknownPkg as PaymentParseResult.Ignored).prefilterReason)
    }
}
