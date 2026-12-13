package io.github.twc528491.betterledger.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
}
