package io.github.twc528491.betterledger.domain.sensing

import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentEventMatcherTest {

    private val matcher = PaymentEventMatcher()
    private val baseTime = 1_734_000_000_000L

    private fun event(
        sourceCategory: NotificationSourceCategory = NotificationSourceCategory.WECHAT,
        channelKey: String = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
        type: TransactionType = TransactionType.EXPENSE,
        amount: Long = 3250L,
        currency: String = "CNY",
        rawMerchant: String? = "星巴克(静安店)",
        cleanedMerchant: String? = rawMerchant?.let { MerchantNameNormalizer.clean(it) },
        patternKey: String? = cleanedMerchant?.let { MerchantNameNormalizer.patternKey(it) },
        cardLast4: String? = null,
        isRefund: Boolean = false,
        occurredAt: Long = baseTime,
        notificationKey: String? = "0|com.tencent.mm|100|wxpay|1000",
        postTime: Long = occurredAt,
        sourceDisplayName: String? = null,
        bankName: String? = null,
    ): ParsedPaymentEvent = ParsedPaymentEvent(
        amount = amount,
        type = type,
        currency = currency,
        channelKey = channelKey,
        cardLast4 = cardLast4,
        rawMerchant = rawMerchant,
        cleanedMerchant = cleanedMerchant,
        patternKey = patternKey,
        isRefund = isRefund,
        occurredAt = occurredAt,
        notificationKey = notificationKey,
        postTime = postTime,
        dedupFingerprint = ParsedPaymentEvent.computeDedupFingerprint(
            sourceCategory = sourceCategory,
            channelKey = channelKey,
            type = type,
            amount = amount,
            currency = currency,
            patternKey = patternKey,
            cardLast4 = cardLast4,
            isRefund = isRefund,
        ),
        sourceCategory = sourceCategory,
        sourceDisplayName = sourceDisplayName,
        bankName = bankName,
    )

    // ---------- 1. 同通知静默防重 ----------

    @Test
    fun `同一条通知重复回调三要素完全一致时静默忽略`() {
        val first = event(notificationKey = "0|com.tencent.mm|101|wx|1000", postTime = baseTime)
        val duplicateCallback = event(notificationKey = "0|com.tencent.mm|101|wx|1000", postTime = baseTime)

        val decision = matcher.evaluate(
            event = duplicateCallback,
            recentCandidates = listOf(RecentPaymentCandidate.fromEvent("pending-1", first)),
        )

        assertEquals(PaymentMatchAction.IGNORE_SAME_NOTIFICATION, decision.action)
        assertEquals("pending-1", decision.matchedCandidateId)
        assertTrue(decision.flags.isEmpty())
    }

    @Test
    fun `notificationKey 为空或 postTime 不同或指纹不同时绝不静默丢弃`() {
        val first = event(notificationKey = "0|com.tencent.mm|101|wx|1000", postTime = baseTime)
        val candidate = RecentPaymentCandidate.fromEvent("pending-1", first)

        // postTime 不同（哪怕仅差 5 秒，属于另一笔通知）-> 不得静默忽略，应标为疑似重复
        val laterDifferentPostTime = event(
            notificationKey = "0|com.tencent.mm|101|wx|1000",
            occurredAt = baseTime + 5_000L,
            postTime = baseTime + 5_000L,
        )
        val d1 = matcher.evaluate(laterDifferentPostTime, listOf(candidate))
        assertEquals(PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE, d1.action)
        assertTrue(PaymentEventFlag.SUSPECTED_DUPLICATE in d1.flags)

        // notificationKey 缺失 -> 不得静默忽略
        val firstNoKey = event(notificationKey = null, postTime = baseTime)
        val secondNoKey = event(notificationKey = null, postTime = baseTime)
        val d2 = matcher.evaluate(secondNoKey, listOf(RecentPaymentCandidate.fromEvent("pending-2", firstNoKey)))
        assertEquals(PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE, d2.action)
    }

    // ---------- 2. 短时疑似重复不吞单 ----------

    @Test
    fun `120秒内连买两杯同价咖啡来自不同通知，不吞单并标注 SUSPECTED_DUPLICATE`() {
        val cup1 = event(
            notificationKey = "0|com.tencent.mm|201|wx|1000",
            occurredAt = baseTime,
            rawMerchant = "星巴克（静安寺店）",
        )
        val cup2 = event(
            notificationKey = "0|com.tencent.mm|202|wx|1000",
            occurredAt = baseTime + 45_000L,
            rawMerchant = "美团-星巴克(静安寺店)",
        )

        val decision = matcher.evaluate(cup2, listOf(RecentPaymentCandidate.fromEvent("pending-cup1", cup1)))

        assertEquals(PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE, decision.action)
        assertEquals("pending-cup1", decision.matchedCandidateId)
        assertEquals(setOf(PaymentEventFlag.SUSPECTED_DUPLICATE), decision.flags)
    }

    @Test
    fun `120秒内无商户名但同渠道同金额不同通知，标注 SUSPECTED_DUPLICATE 且超过时间窗则视为新交易`() {
        val first = event(
            notificationKey = "0|com.tencent.mm|301|wx|1000",
            occurredAt = baseTime,
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
        )
        val candidate = RecentPaymentCandidate.fromEvent("pending-nomerchant", first)

        val withinWindow = event(
            notificationKey = "0|com.tencent.mm|302|wx|1000",
            occurredAt = baseTime + 120_000L, // 恰好 120s 边界
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
        )
        val dWithin = matcher.evaluate(withinWindow, listOf(candidate))
        assertEquals(PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE, dWithin.action)

        val outsideWindow = event(
            notificationKey = "0|com.tencent.mm|303|wx|1000",
            occurredAt = baseTime + 120_001L, // 超过 120s
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
        )
        val dOutside = matcher.evaluate(outsideWindow, listOf(candidate))
        assertEquals(PaymentMatchAction.CREATE_NEW, dOutside.action)
        assertTrue(dOutside.flags.isEmpty())
    }

    // ---------- 3. 跨源合并建议 ----------

    @Test
    fun `微信支付与银行短信180秒内同额同向到达，返回跨源合并建议并补全商户与卡尾号`() {
        val wechatEvent = event(
            sourceCategory = NotificationSourceCategory.WECHAT,
            channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
            amount = 3250L,
            rawMerchant = "美团-星巴克（静安寺店）",
            cardLast4 = null,
            occurredAt = baseTime,
            notificationKey = "0|com.tencent.mm|401|wx|1000",
            sourceDisplayName = "微信支付",
        )
        val bankSmsEvent = event(
            sourceCategory = NotificationSourceCategory.SMS,
            channelKey = "bank_card_8888",
            amount = 3250L,
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
            cardLast4 = "8888",
            occurredAt = baseTime + 15_000L,
            notificationKey = "0|com.android.mms|402|sms|1000",
            sourceDisplayName = "工商银行",
            bankName = "工商银行",
        )

        val decision = matcher.evaluate(
            event = bankSmsEvent,
            recentCandidates = listOf(RecentPaymentCandidate.fromEvent("pending-wx", wechatEvent)),
        )

        assertEquals(PaymentMatchAction.MERGE_CROSS_SOURCE, decision.action)
        assertEquals("pending-wx", decision.matchedCandidateId)
        assertEquals(setOf(PaymentEventFlag.CROSS_SOURCE_MERGED), decision.flags)

        val merge = decision.mergeSuggestion
        assertNotNull(merge)
        assertEquals("星巴克", merge!!.mergedCleanedMerchant)
        assertEquals("星巴克", merge.mergedPatternKey)
        assertEquals("8888", merge.mergedCardLast4)
        assertEquals("bank_card_8888", merge.preferredChannelKey)
        assertTrue(merge.summary.contains("微信支付"))
        assertTrue(merge.summary.contains("工商银行(尾号8888)"))
        assertTrue(merge.summary.contains("星巴克"))
    }

    @Test
    fun `银行短信先到、支付宝后到，同样触发跨源合并建议`() {
        val bankSms = event(
            sourceCategory = NotificationSourceCategory.SMS,
            channelKey = "bank_card_1234",
            amount = 2990L,
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
            cardLast4 = "1234",
            occurredAt = baseTime,
            notificationKey = "0|com.android.mms|501|sms|1000",
            bankName = "招商银行",
        )
        val alipay = event(
            sourceCategory = NotificationSourceCategory.ALIPAY,
            channelKey = ParsedPaymentEvent.CHANNEL_ALIPAY,
            amount = 2990L,
            rawMerchant = "瑞幸咖啡(徐家汇店)",
            cardLast4 = null,
            occurredAt = baseTime + 10_000L,
            notificationKey = "0|com.eg.android.AlipayGphone|502|ali|1000",
            sourceDisplayName = "支付宝",
        )

        val decision = matcher.evaluate(alipay, listOf(RecentPaymentCandidate.fromEvent("pending-sms", bankSms)))
        assertEquals(PaymentMatchAction.MERGE_CROSS_SOURCE, decision.action)
        assertEquals("瑞幸咖啡", decision.mergeSuggestion!!.mergedCleanedMerchant)
        assertEquals("1234", decision.mergeSuggestion!!.mergedCardLast4)
        assertTrue(decision.mergeSuggestion!!.summary.contains("支付宝"))
        assertTrue(decision.mergeSuggestion!!.summary.contains("招商银行(尾号1234)"))
    }

    @Test
    fun `商户冲突、卡尾号冲突或超出180秒时间窗时不误合并`() {
        val wechat = event(
            sourceCategory = NotificationSourceCategory.WECHAT,
            channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
            amount = 3000L,
            rawMerchant = "星巴克",
            cardLast4 = "1234",
            occurredAt = baseTime,
            notificationKey = "0|com.tencent.mm|601|wx|1000",
        )
        val candidate = RecentPaymentCandidate.fromEvent("pending-wx", wechat)

        // 商户冲突
        val bankDifferentMerchant = event(
            sourceCategory = NotificationSourceCategory.SMS,
            channelKey = "bank_card_1234",
            amount = 3000L,
            rawMerchant = "全家便利店",
            cardLast4 = "1234",
            occurredAt = baseTime + 10_000L,
            notificationKey = "0|com.android.mms|602|sms|1000",
        )
        assertEquals(PaymentMatchAction.CREATE_NEW, matcher.evaluate(bankDifferentMerchant, listOf(candidate)).action)

        // 卡尾号冲突
        val bankDifferentCard = event(
            sourceCategory = NotificationSourceCategory.SMS,
            channelKey = "bank_card_9999",
            amount = 3000L,
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
            cardLast4 = "9999",
            occurredAt = baseTime + 10_000L,
            notificationKey = "0|com.android.mms|603|sms|1000",
        )
        assertEquals(PaymentMatchAction.CREATE_NEW, matcher.evaluate(bankDifferentCard, listOf(candidate)).action)

        // 超出 180 秒
        val bankTooLate = event(
            sourceCategory = NotificationSourceCategory.SMS,
            channelKey = "bank_card_1234",
            amount = 3000L,
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
            cardLast4 = "1234",
            occurredAt = baseTime + 181_000L,
            notificationKey = "0|com.android.mms|604|sms|1000",
        )
        assertEquals(PaymentMatchAction.CREATE_NEW, matcher.evaluate(bankTooLate, listOf(candidate)).action)
    }

    @Test
    fun `已完成跨源合并的记录不再参与二次跨源合并，30秒内第二笔同价消费标为 SUSPECTED_DUPLICATE 不吞单`() {
        // 第一笔星巴克已完成微信+工行短信跨源合并，持久化后 channelKey 为 bank_card_8888 且带 CROSS_SOURCE_MERGED 标记
        val mergedCandidate = RecentPaymentCandidate(
            id = "pending-merged-cup1",
            sourceCategory = RecentPaymentCandidate.inferSourceCategory("bank_card_8888"),
            channelKey = "bank_card_8888",
            type = TransactionType.EXPENSE,
            amount = 3250L,
            currency = "CNY",
            rawMerchant = "美团-星巴克（静安寺店）",
            cleanedMerchant = "星巴克",
            patternKey = "星巴克",
            cardLast4 = "8888",
            isRefund = false,
            occurredAt = baseTime,
            notificationKey = "0|com.tencent.mm|801|wx|1000",
            postTime = baseTime,
            dedupFingerprint = "fp-cup1",
            sourceDisplayName = "工商银行",
            bankName = "工商银行",
            flags = setOf(PaymentEventFlag.CROSS_SOURCE_MERGED),
        )

        // 30 秒后连买第二杯同价星巴克（微信支付到达）
        val secondCupWeChat = event(
            sourceCategory = NotificationSourceCategory.WECHAT,
            channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY,
            amount = 3250L,
            rawMerchant = "星巴克(静安寺店)",
            occurredAt = baseTime + 30_000L,
            notificationKey = "0|com.tencent.mm|802|wx|1000",
        )

        val decision = matcher.evaluate(secondCupWeChat, listOf(mergedCandidate))
        assertEquals(PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE, decision.action)
        assertEquals("pending-merged-cup1", decision.matchedCandidateId)
        assertEquals(setOf(PaymentEventFlag.SUSPECTED_DUPLICATE), decision.flags)
        assertNull(decision.mergeSuggestion)
    }

    // ---------- 4. 退款标记保留与编码 ----------

    @Test
    fun `退款事件在新建、疑似重复与跨源合并场景下均保留 REFUND 标记`() {
        val refund1 = event(
            sourceCategory = NotificationSourceCategory.ALIPAY,
            channelKey = ParsedPaymentEvent.CHANNEL_ALIPAY,
            type = TransactionType.INCOME,
            amount = 5880L,
            rawMerchant = "淘宝",
            isRefund = true,
            occurredAt = baseTime,
            notificationKey = "0|com.eg.android.AlipayGphone|701|ali|1000",
        )
        val dNew = matcher.evaluate(refund1, emptyList())
        assertEquals(PaymentMatchAction.CREATE_NEW, dNew.action)
        assertEquals(setOf(PaymentEventFlag.REFUND), dNew.flags)
        assertNull(dNew.mergeSuggestion)

        val refundBank = event(
            sourceCategory = NotificationSourceCategory.SMS,
            channelKey = "bank_card_1234",
            type = TransactionType.INCOME,
            amount = 5880L,
            rawMerchant = null,
            cleanedMerchant = null,
            patternKey = null,
            cardLast4 = "1234",
            isRefund = true,
            occurredAt = baseTime + 20_000L,
            notificationKey = "0|com.android.mms|702|sms|1000",
            bankName = "招商银行",
        )
        val dMerge = matcher.evaluate(refundBank, listOf(RecentPaymentCandidate.fromEvent("p-r1", refund1)))
        assertEquals(PaymentMatchAction.MERGE_CROSS_SOURCE, dMerge.action)
        assertEquals(setOf(PaymentEventFlag.REFUND, PaymentEventFlag.CROSS_SOURCE_MERGED), dMerge.flags)

        val encoded = PaymentEventFlag.encode(dMerge.flags)
        assertEquals(dMerge.flags, PaymentEventFlag.decode(encoded))
    }
}
