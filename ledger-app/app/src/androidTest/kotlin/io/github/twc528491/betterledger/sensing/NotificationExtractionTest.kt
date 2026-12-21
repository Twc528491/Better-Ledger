package io.github.twc528491.betterledger.sensing

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.sensing.PaymentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 从真实的系统通知对象读取其余文字字段。 */
@RunWith(AndroidJUnit4::class)
class NotificationExtractionTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun builder(text: String?) = NotificationCompat.Builder(context, "test")
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setContentTitle("微信支付")
        .setContentText(text)

    @Suppress("DEPRECATION")
    private fun signalOf(notification: Notification) = PaymentNotificationListenerService.extractSignal(
        StatusBarNotification(
            "com.tencent.mm", "com.tencent.mm", 1, "tag", 10_000, 0, 0, notification,
            Process.myUserHandle(), 1_700_000_000_000L,
        ),
    )

    @Test
    fun readsInboxLinesAndSummary() {
        val signal = signalOf(
            builder("已支付¥22.00").setStyle(
                NotificationCompat.InboxStyle().addLine("已支付¥22.00").addLine("收款方：某某面馆").setSummaryText("微信"),
            ).build(),
        )
        assertEquals(listOf("已支付¥22.00", "收款方：某某面馆", "微信"), signal.extraLines)
        assertEquals("某某面馆", PaymentParser.Default.parseOrNull(signal)?.cleanedMerchant)
    }

    @Test
    fun keepsMessageSendersSoChatChecksStillApply() {
        val friend = Person.Builder().setName("张三").build()
        val signal = signalOf(
            builder("在吗").setStyle(
                NotificationCompat.MessagingStyle(Person.Builder().setName("我").build())
                    .addMessage("我已支付¥20.00", 1L, friend),
            ).build(),
        )
        assertEquals(listOf("张三: 我已支付¥20.00"), signal.extraLines)
        assertEquals(null, PaymentParser.Default.parseOrNull(signal))
    }

    @Test
    fun plainNotificationHasNoExtraLines() {
        assertTrue(signalOf(builder("已支付¥22.00").build()).extraLines.isEmpty())
    }
}
