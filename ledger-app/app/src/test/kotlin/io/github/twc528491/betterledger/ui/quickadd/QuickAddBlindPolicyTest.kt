package io.github.twc528491.betterledger.ui.quickadd

import io.github.twc528491.betterledger.domain.model.Merchant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickAddBlindPolicyTest {

    private val sampleMerchants = listOf(
        Merchant(id = "m1", ledgerId = "l1", name = "公司楼下私密咖啡", createdAt = 1L, isArchived = false),
        Merchant(id = "m2", ledgerId = "l1", name = "星巴克", createdAt = 2L, isArchived = false),
    )

    @Test
    fun `安全锁开启时盲记策略彻底隐藏已有商家列表、商家ID与历史商家名`() {
        assertTrue(QuickAddBlindPolicy.exposedMerchants(blindMode = true, sampleMerchants).isEmpty())
        assertNull(QuickAddBlindPolicy.exposedMerchantId(blindMode = true, predictedMerchantId = "m1"))
        assertEquals(
            "星巴克",
            QuickAddBlindPolicy.initialMerchantText(
                blindMode = true,
                rawMerchant = "微信支付-星巴克（静安店）",
                matchedMerchantName = "公司楼下私密咖啡",
            ),
        )
    }

    @Test
    fun `安全锁关闭时正常暴露商家列表与匹配商家信息`() {
        assertEquals(2, QuickAddBlindPolicy.exposedMerchants(blindMode = false, sampleMerchants).size)
        assertEquals("m1", QuickAddBlindPolicy.exposedMerchantId(blindMode = false, predictedMerchantId = "m1"))
        assertEquals(
            "公司楼下私密咖啡",
            QuickAddBlindPolicy.initialMerchantText(
                blindMode = false,
                rawMerchant = "星巴克（静安店）",
                matchedMerchantName = "公司楼下私密咖啡",
            ),
        )
    }
}
