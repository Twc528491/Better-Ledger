package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.data.repository.PendingPaymentValidation
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentFlags
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.CrossSourceMergeSuggestion
import io.github.twc528491.betterledger.domain.sensing.PaymentEventFlag
import io.github.twc528491.betterledger.domain.sensing.PaymentMatchAction
import io.github.twc528491.betterledger.domain.sensing.PaymentMatchDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentNotificationPresenterTest {

    @Test
    fun `notificationIdFor 与 requestCode 稳定且互斥`() {
        val idA1 = PaymentNotificationPresenter.notificationIdFor("payment-alpha")
        val idA2 = PaymentNotificationPresenter.notificationIdFor("payment-alpha")
        val idB = PaymentNotificationPresenter.notificationIdFor("payment-beta")

        assertEquals(idA1, idA2)
        assertTrue(idA1 > 0)
        assertTrue(idB > 0)
        assertNotEquals(idA1, idB)

        val rc0 = PaymentNotificationPresenter.requestCodeFor(idA1, 0)
        val rc1 = PaymentNotificationPresenter.requestCodeFor(idA1, 1)
        val rc2 = PaymentNotificationPresenter.requestCodeFor(idA1, 2)
        assertEquals(3, setOf(rc0, rc1, rc2).size)
    }

    @Test
    fun `锁屏 publicVersion 文案绝不泄露金额商户或分类，解锁后文案展示完整提示`() {
        val copy = PaymentNotificationPresenter.composeNotificationCopy(
            publicTitle = "Better Ledger",
            publicText = "检测到一笔新账单，解锁后查看",
            typeText = "支出",
            formattedAmount = "¥38.50",
            flagPrefix = "疑似重复",
            merchantDisplay = "星巴克",
            predictionText = "预测：餐饮 / 咖啡",
            channelLabel = "微信支付",
            reviewHint = "需人工核对",
        )

        // 锁屏脱敏版本严禁出现金额、商户名或分类名
        assertEquals("Better Ledger", copy.publicTitle)
        assertEquals("检测到一笔新账单，解锁后查看", copy.publicText)
        listOf("38.50", "星巴克", "咖啡").forEach { assertFalse(copy.publicText.contains(it)) }

        // 解锁后展示完整预测摘要；需要核对时附说明
        assertEquals("疑似重复 · 支出 ¥38.50", copy.privateTitle)
        assertEquals("星巴克 · 预测：餐饮 / 咖啡 · 需人工核对", copy.privateText)
    }

    private fun bodyOf(merchant: String?, prediction: String?) = PaymentNotificationPresenter.composeNotificationCopy(
        publicTitle = "Better Ledger", publicText = "检测到一笔新账单，解锁后查看", typeText = "支出",
        formattedAmount = "¥22.00", flagPrefix = null, merchantDisplay = merchant, predictionText = prediction,
        channelLabel = "微信支付", reviewHint = null,
    ).privateText

    @Test
    fun `正文写明预测，没有商户和分类时用来源兜底`() {
        assertEquals("预测：餐饮 / 午餐", bodyOf(null, "预测：餐饮 / 午餐"))
        assertEquals("未能预测分类", bodyOf(null, "未能预测分类"))
        assertEquals("某某面馆 · 未能预测分类", bodyOf("某某面馆", "未能预测分类"))
        assertEquals("微信支付", bodyOf(null, null))
    }

    private val payment = PendingPayment(
        id = "p", ledgerId = "l", channelKey = "wechat_pay", rawMerchant = null,
        predictedType = TransactionType.EXPENSE, amount = 2_200L, currency = "CNY", predictedAccountId = "a",
        predictedTargetAccountId = null, predictedCategoryId = "c", predictedMerchantId = null, confidenceLevel = "LOW",
        flags = emptySet(), dedupFingerprint = "f", mergedSourceSummary = null, status = PendingPaymentStatus.PENDING,
        occurredAt = 1L, createdAt = 1L, updatedAt = 1L,
    )

    private fun kindOf(
        payment: PendingPayment,
        categoryCleared: Boolean = false,
        early: Boolean = false,
        accountFallback: Boolean = false,
    ) = PaymentNotificationKind.of(
        PendingPaymentValidation(
            payment = payment, ledgerAvailable = true, ledgerFallbackApplied = false, currencyMatchesLedger = true,
            accountFallbackApplied = accountFallback, targetAccountCleared = false, categoryCleared = categoryCleared,
            merchantCleared = false, requiresEarlyTimeConfirmation = early,
        ),
    )

    @Test
    fun `按钮种类：齐全可直接记账，只差分类去选分类，其余要核对`() {
        assertEquals(PaymentNotificationKind.CONFIRM, kindOf(payment))
        assertEquals(PaymentNotificationKind.CHOOSE_CATEGORY, kindOf(payment.copy(predictedCategoryId = null)))
        assertEquals(
            PaymentNotificationKind.CHOOSE_CATEGORY,
            kindOf(payment.copy(predictedCategoryId = null), categoryCleared = true),
        )
        assertEquals(PaymentNotificationKind.REVIEW, kindOf(payment, early = true))
        assertEquals(PaymentNotificationKind.REVIEW, kindOf(payment, accountFallback = true))
        listOf(
            PendingPaymentFlags.SUSPECTED_DUPLICATE, PendingPaymentFlags.CROSS_SOURCE_MERGED, PendingPaymentFlags.REFUND,
        ).forEach { flag ->
            assertEquals(PaymentNotificationKind.REVIEW, kindOf(payment.copy(flags = setOf(flag))))
            // 缺分类但同时有需要核对的标记时，仍以核对为准
            assertEquals(
                PaymentNotificationKind.REVIEW,
                kindOf(payment.copy(flags = setOf(flag), predictedCategoryId = null)),
            )
        }

        val transfer = payment.copy(predictedType = TransactionType.TRANSFER, predictedCategoryId = null)
        assertEquals(PaymentNotificationKind.REVIEW, kindOf(transfer))
        assertEquals(PaymentNotificationKind.CONFIRM, kindOf(transfer.copy(predictedTargetAccountId = "b")))
    }

    @Test
    fun `跨源合并目标已确认或忽略时降级为疑似重复并清空合并摘要`() {
        val mergeDecision = PaymentMatchDecision(
            action = PaymentMatchAction.MERGE_CROSS_SOURCE,
            flags = setOf(PaymentEventFlag.CROSS_SOURCE_MERGED, PaymentEventFlag.REFUND),
            matchedCandidateId = "confirmed-1",
            mergeSuggestion = CrossSourceMergeSuggestion(
                matchedCandidateId = "confirmed-1",
                mergedRawMerchant = "全家便利店",
                mergedCleanedMerchant = "全家便利店",
                mergedPatternKey = "全家便利店",
                mergedCardLast4 = "1234",
                preferredChannelKey = "bank_card_1234",
                summary = "微信支付 + 招行短信(尾号1234)",
            ),
        )

        val (flags, summary) = SensingCoordinator.resolveUnmergedFlagsAndSummary(mergeDecision)
        assertEquals(
            setOf(PendingPaymentFlags.SUSPECTED_DUPLICATE, PendingPaymentFlags.REFUND),
            flags,
        )
        assertFalse(PendingPaymentFlags.CROSS_SOURCE_MERGED in flags)
        assertNull(summary)

        val normalDup = PaymentMatchDecision(
            action = PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE,
            flags = setOf(PaymentEventFlag.SUSPECTED_DUPLICATE),
        )
        val (dupFlags, dupSummary) = SensingCoordinator.resolveUnmergedFlagsAndSummary(normalDup)
        assertEquals(setOf(PendingPaymentFlags.SUSPECTED_DUPLICATE), dupFlags)
        assertNull(dupSummary)
    }

    @Test
    fun `resolveNotificationWhen 对过旧或未来事件时间回退当前时间避免被 Android 16 静默丢弃`() {
        val now = 1_750_000_000_000L
        val recent = now - 5_000L
        val thirtyDaysAgo = now - 30L * 24L * 60L * 60L * 1000L
        val farFuture = now + 24L * 60L * 60L * 1000L

        assertEquals(recent, PaymentNotificationPresenter.resolveNotificationWhen(recent, now))
        assertEquals(now, PaymentNotificationPresenter.resolveNotificationWhen(thirtyDaysAgo, now))
        assertEquals(now, PaymentNotificationPresenter.resolveNotificationWhen(farFuture, now))
    }
}
