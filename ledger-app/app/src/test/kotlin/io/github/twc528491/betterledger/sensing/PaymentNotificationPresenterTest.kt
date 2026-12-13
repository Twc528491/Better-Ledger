package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.domain.model.PendingPaymentFlags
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
            categoryName = "餐饮 / 咖啡",
            channelLabel = "微信支付",
            needsManualReview = false,
            needsManualReviewHint = "需人工核对，请点开记账小窗确认",
            tapHint = "点击打开记账小窗",
        )

        // 锁屏脱敏版本严禁出现金额、商户名或分类名
        assertEquals("Better Ledger", copy.publicTitle)
        assertEquals("检测到一笔新账单，解锁后查看", copy.publicText)
        assertFalse(copy.publicText.contains("38.50"))
        assertFalse(copy.publicText.contains("星巴克"))
        assertFalse(copy.publicText.contains("咖啡"))

        // 解锁后展示完整预测摘要
        assertEquals("疑似重复 · 支出 ¥38.50", copy.privateTitle)
        assertTrue(copy.privateText.contains("星巴克"))
        assertTrue(copy.privateText.contains("餐饮 / 咖啡"))
        assertTrue(copy.privateText.contains("点击打开记账小窗"))

        // 降级需人工核对模式应引导点开小窗
        val reviewCopy = PaymentNotificationPresenter.composeNotificationCopy(
            publicTitle = "Better Ledger",
            publicText = "检测到一笔新账单，解锁后查看",
            typeText = "支出",
            formattedAmount = "¥52.00",
            flagPrefix = null,
            merchantDisplay = "盒马鲜生",
            categoryName = null,
            channelLabel = "云闪付",
            needsManualReview = true,
            needsManualReviewHint = "需人工核对，请点开记账小窗确认",
            tapHint = "点击打开记账小窗",
        )
        assertEquals("支出 ¥52.00", reviewCopy.privateTitle)
        assertTrue(reviewCopy.privateText.contains("需人工核对"))
        assertFalse(reviewCopy.publicText.contains("52.00"))
        assertFalse(reviewCopy.publicText.contains("盒马"))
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
