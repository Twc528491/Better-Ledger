package io.github.twc528491.betterledger.domain.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationWhitelistTest {

    @Test
    fun `核心支付应用包名被正确识别并分类`() {
        assertTrue(NotificationWhitelist.isWhitelisted("com.tencent.mm"))
        assertEquals(NotificationSourceCategory.WECHAT, NotificationWhitelist.classify("com.tencent.mm"))

        assertTrue(NotificationWhitelist.isWhitelisted("com.eg.android.AlipayGphone"))
        assertEquals(NotificationSourceCategory.ALIPAY, NotificationWhitelist.classify("com.eg.android.AlipayGphone"))

        assertTrue(NotificationWhitelist.isWhitelisted("com.unionpay"))
        assertEquals(NotificationSourceCategory.UNIONPAY, NotificationWhitelist.classify("com.unionpay"))
    }

    @Test
    fun `主流银行 App 与系统及国产短信 App 被正确识别`() {
        val bankPackages = listOf(
            "com.icbc",
            "com.chinamworld.main",
            "com.chinamworld.bocmbci",
            "com.android.bankabc",
            "com.bankcomm.Bankcomm",
            "cmb.pb",
            "com.cmbchina.ccd.pluto.cmbActivity",
            "com.pingan.paces.ccms",
        )
        bankPackages.forEach { pkg ->
            assertTrue("Expected bank package whitelisted: $pkg", NotificationWhitelist.isWhitelisted(pkg))
            assertEquals(NotificationSourceCategory.BANK, NotificationWhitelist.classify(pkg))
            assertNotNull(NotificationWhitelist.findEntry(pkg))
        }

        val smsPackages = listOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.android.messaging",
            "com.samsung.android.messaging",
            "com.miui.mms",
            "com.huawei.mms",
            "com.hihonor.mms",
            "com.coloros.mms",
            "com.oplus.mms",
            "com.vivo.message",
        )
        smsPackages.forEach { pkg ->
            assertTrue("Expected SMS package whitelisted: $pkg", NotificationWhitelist.isWhitelisted(pkg))
            assertEquals(NotificationSourceCategory.SMS, NotificationWhitelist.classify(pkg))
        }
    }

    @Test
    fun `非白名单包名、空值与大小写不匹配均立即拦截`() {
        val rejected = listOf(
            null,
            "",
            "   ",
            "com.android.shell",
            "com.tencent.mobileqq",
            "com.ss.android.ugc.aweme",
            "com.tencent.MM",
            "com.eg.android.alipaygphone",
            "io.github.twc528491.betterledger",
        )
        rejected.forEach { pkg ->
            assertFalse("Expected rejected: $pkg", NotificationWhitelist.isWhitelisted(pkg))
            assertNull(NotificationWhitelist.classify(pkg))
            assertNull(NotificationWhitelist.findEntry(pkg))
        }
    }

    @Test
    fun `按分类反查白名单集合与主映射一致`() {
        NotificationSourceCategory.entries.forEach { category ->
            val pkgs = NotificationWhitelist.packagesFor(category)
            assertTrue("Category $category should not be empty", pkgs.isNotEmpty())
            pkgs.forEach { pkg ->
                assertEquals(category, NotificationWhitelist.classify(pkg))
            }
        }
    }
}
