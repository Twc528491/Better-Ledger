package io.github.twc528491.betterledger.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensingPermissionsTest {

    private fun status(listener: Boolean, post: Boolean) = SensingPermissionStatus(
        hasNotificationListenerAccess = listener,
        hasPostNotificationsPermission = post,
        isIgnoringBatteryOptimizations = false,
        requiresRestrictedSettingsGuide = false,
    )

    @Test
    fun `一切就绪时没有问题`() {
        assertTrue(SensingPermissions.setupIssues(status(listener = true, post = true), listenerConnected = true).isEmpty())
    }

    @Test
    fun `未授予通知使用权时只提示授权，不重复提示未连接`() {
        assertEquals(
            listOf(SensingSetupIssue.LISTENER_ACCESS_MISSING),
            SensingPermissions.setupIssues(status(listener = false, post = true), listenerConnected = false),
        )
    }

    @Test
    fun `已授权但服务没连上时提示未连接`() {
        assertEquals(
            listOf(SensingSetupIssue.LISTENER_NOT_CONNECTED),
            SensingPermissions.setupIssues(status(listener = true, post = true), listenerConnected = false),
        )
    }

    @Test
    fun `缺通知发送权会与其他问题一起列出`() {
        assertEquals(
            listOf(SensingSetupIssue.LISTENER_NOT_CONNECTED, SensingSetupIssue.POST_NOTIFICATIONS_MISSING),
            SensingPermissions.setupIssues(status(listener = true, post = false), listenerConnected = false),
        )
        assertEquals(
            listOf(SensingSetupIssue.POST_NOTIFICATIONS_MISSING),
            SensingPermissions.setupIssues(status(listener = true, post = false), listenerConnected = true),
        )
    }

    @Test
    fun `仅小米 红米 POCO 显示自启动引导`() {
        listOf("Xiaomi", "xiaomi", " Redmi ", "POCO").forEach { assertTrue(it, SensingPermissions.isXiaomiFamily(it)) }
        listOf("samsung", "HUAWEI", "OPPO", "", null).forEach { assertFalse(it.toString(), SensingPermissions.isXiaomiFamily(it)) }
    }
}
