package io.github.twc528491.betterledger.sensing

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActivity
import io.github.twc528491.betterledger.util.LocaleContext
import io.github.twc528491.betterledger.util.Money

/**
 * 通知展示文案快照（纯数据，便于单测验证锁屏隐私遮罩与脱敏边界）。
 */
data class PaymentNotificationCopy(
    val publicTitle: String,
    val publicText: String,
    val privateTitle: String,
    val privateText: String,
)

/**
 * 实时支付感应通知展示器（Android 15/16 合规 + 锁屏隐私保护）：
 *
 * 1. 使用高优先级渠道（`IMPORTANCE_HIGH`），设置 `VISIBILITY_PRIVATE` + 脱敏 `publicVersion`：
 *    锁屏界面仅显示「Better Ledger · 检测到一笔新账单，解锁后查看」，绝不泄露金额、商户或分类；
 * 2. 解锁后展示金额、商户（如有）、预测分类，并提供快捷动作：「直接按预测记账」与「忽略」，
 *    所有快捷动作均配置 `setAuthenticationRequired(true)`（Android 12+ 强制解锁后才执行）；
 * 3. 点击通知本体直达独立透明小窗 [QuickAddActivity]，绝不拉起 `MainActivity`；
 * 4. 绝不展示账户余额、本月支出或任何历史账单，绝不输出原始通知日志。
 */
class PaymentNotificationPresenter(context: Context) {

    private val appContext = context.applicationContext

    fun ensureChannel() {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val localized = LocaleContext.of(appContext)
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        val name = localized.getString(R.string.notif_payment_channel_name)
        val description = localized.getString(R.string.notif_payment_channel_desc)
        if (existing != null) {
            if (existing.name != name || existing.description != description) {
                existing.name = name
                existing.description = description
                manager.createNotificationChannel(existing)
            }
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            name,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            this.description = description
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * 发送或更新待确认账单通知（含锁屏脱敏 `publicVersion` 与「直接按预测记账」「忽略」动作）。
     */
    @SuppressLint("MissingPermission")
    fun showPendingPayment(
        payment: PendingPayment,
        categoryName: String? = null,
    ): Boolean {
        if (!SensingPermissions.hasPostNotificationsPermission(appContext)) return false
        ensureChannel()

        val localized = LocaleContext.of(appContext)
        val copy = buildCopy(
            payment = payment,
            categoryName = categoryName,
            needsManualReview = false,
            localizedContext = localized,
        )
        val notificationId = notificationIdFor(payment.id)
        val publicNotification = buildPublicVersion(copy)
        val contentIntent = buildQuickAddPendingIntent(payment.id, notificationId)

        val quickConfirmAction = NotificationCompat.Action.Builder(
            0,
            localized.getString(R.string.notif_payment_action_quick_confirm),
            buildActionPendingIntent(
                action = NotificationActionReceiver.ACTION_QUICK_CONFIRM,
                paymentId = payment.id,
                requestCode = requestCodeFor(notificationId, REQUEST_OFFSET_CONFIRM),
            ),
        )
            .setAuthenticationRequired(true)
            .build()

        val dismissAction = NotificationCompat.Action.Builder(
            0,
            localized.getString(R.string.notif_payment_action_dismiss),
            buildActionPendingIntent(
                action = NotificationActionReceiver.ACTION_DISMISS,
                paymentId = payment.id,
                requestCode = requestCodeFor(notificationId, REQUEST_OFFSET_DISMISS),
            ),
        )
            .setAuthenticationRequired(true)
            .build()

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(copy.privateTitle)
            .setContentText(copy.privateText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.privateText))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setWhen(resolveNotificationWhen(payment.occurredAt))
            .setContentIntent(contentIntent)
            .addAction(quickConfirmAction)
            .addAction(dismissAction)
            .build()

        return runCatching {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }

    /**
     * 当后台快捷记账触发需人工确认条件（早于账户起始时间、缺分类/转入账户、疑似重复、跨源合并、退款或关联失效）时，
     * 保留 `PENDING` 状态并更新通知，引导用户点击打开记账小窗完成确认。
     */
    @SuppressLint("MissingPermission")
    fun showNeedsManualReview(
        payment: PendingPayment,
        categoryName: String? = null,
    ): Boolean {
        if (!SensingPermissions.hasPostNotificationsPermission(appContext)) return false
        ensureChannel()

        val localized = LocaleContext.of(appContext)
        val copy = buildCopy(
            payment = payment,
            categoryName = categoryName,
            needsManualReview = true,
            localizedContext = localized,
        )
        val notificationId = notificationIdFor(payment.id)
        val publicNotification = buildPublicVersion(copy)
        val contentIntent = buildQuickAddPendingIntent(payment.id, notificationId)

        val openAction = NotificationCompat.Action.Builder(
            0,
            localized.getString(R.string.notif_payment_action_open_quick_add),
            contentIntent,
        )
            .setAuthenticationRequired(true)
            .build()

        val dismissAction = NotificationCompat.Action.Builder(
            0,
            localized.getString(R.string.notif_payment_action_dismiss),
            buildActionPendingIntent(
                action = NotificationActionReceiver.ACTION_DISMISS,
                paymentId = payment.id,
                requestCode = requestCodeFor(notificationId, REQUEST_OFFSET_DISMISS),
            ),
        )
            .setAuthenticationRequired(true)
            .build()

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(copy.privateTitle)
            .setContentText(copy.privateText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.privateText))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setWhen(resolveNotificationWhen(payment.occurredAt))
            .setContentIntent(contentIntent)
            .addAction(openAction)
            .addAction(dismissAction)
            .build()

        return runCatching {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }

    /** 撤掉指定待确认记录对应的通知。 */
    fun cancel(paymentId: String) {
        runCatching {
            NotificationManagerCompat.from(appContext).cancel(notificationIdFor(paymentId))
        }
    }

    /** 批量撤掉多条待确认记录对应的通知。 */
    fun cancelAll(paymentIds: Collection<String>) {
        val nm = NotificationManagerCompat.from(appContext)
        paymentIds.forEach { id ->
            runCatching { nm.cancel(notificationIdFor(id)) }
        }
    }

    internal fun buildCopy(
        payment: PendingPayment,
        categoryName: String?,
        needsManualReview: Boolean,
        localizedContext: Context = LocaleContext.of(appContext),
    ): PaymentNotificationCopy {
        val typeText = when (payment.predictedType) {
            TransactionType.EXPENSE -> localizedContext.getString(R.string.type_expense)
            TransactionType.INCOME -> localizedContext.getString(R.string.type_income)
            TransactionType.TRANSFER -> localizedContext.getString(R.string.type_transfer)
        }
        val formattedAmount = Money.formatWithCurrency(payment.amount, payment.currency)
        val flagPrefix = when {
            payment.isSuspectedDuplicate -> localizedContext.getString(R.string.notif_payment_flag_duplicate)
            payment.isCrossSourceMerged -> localizedContext.getString(R.string.notif_payment_flag_merged)
            payment.isRefund -> localizedContext.getString(R.string.notif_payment_flag_refund)
            else -> null
        }
        val channelLabel = PaymentChannelLabels.displayName(localizedContext, payment.channelKey)
        val cleanedMerchant = payment.rawMerchant
            ?.let { MerchantNameNormalizer.clean(it) ?: it.trim().takeIf(String::isNotEmpty) }

        return composeNotificationCopy(
            publicTitle = localizedContext.getString(R.string.notif_payment_public_title),
            publicText = localizedContext.getString(R.string.notif_payment_public_text),
            typeText = typeText,
            formattedAmount = formattedAmount,
            flagPrefix = flagPrefix,
            merchantDisplay = cleanedMerchant,
            categoryName = categoryName?.trim()?.takeIf { it.isNotEmpty() },
            channelLabel = channelLabel,
            needsManualReview = needsManualReview,
            needsManualReviewHint = localizedContext.getString(R.string.notif_payment_needs_review_text),
            tapHint = localizedContext.getString(R.string.notif_payment_tap_to_edit),
        )
    }

    private fun buildPublicVersion(copy: PaymentNotificationCopy): Notification =
        NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(copy.publicTitle)
            .setContentText(copy.publicText)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

    private fun buildQuickAddPendingIntent(paymentId: String, notificationId: Int): PendingIntent {
        val intent = QuickAddActivity.createIntent(appContext, paymentId)
        return PendingIntent.getActivity(
            appContext,
            requestCodeFor(notificationId, REQUEST_OFFSET_CONTENT),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildActionPendingIntent(
        action: String,
        paymentId: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(appContext, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationActionReceiver.EXTRA_PAYMENT_ID, paymentId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "payment_sensing_alerts"

        private const val NOTIFICATION_ID_BASE = 20_000
        private const val NOTIFICATION_ID_MODULO = 400_000
        private const val REQUEST_OFFSET_CONTENT = 0
        private const val REQUEST_OFFSET_CONFIRM = 1
        private const val REQUEST_OFFSET_DISMISS = 2
        private const val MAX_NOTIFICATION_AGE_MS = 12L * 60L * 60L * 1000L
        private const val MAX_FUTURE_SKEW_MS = 5L * 60L * 1000L

        /**
         * 计算通知展示时间戳：
         * Android 16 的 `NotificationManagerService` 会静默丢弃 `when` 过旧的通知，
         * 因此仅在事件时间距今 12 小时内（且未明显超前于当前时间）保留 `occurredAt`，
         * 否则回退为通知到达时间 `nowMs`，保证历史补记/早于账户起始时间的交易通知必定正常入队。
         */
        internal fun resolveNotificationWhen(
            occurredAt: Long,
            nowMs: Long = System.currentTimeMillis(),
        ): Long = if (occurredAt in (nowMs - MAX_NOTIFICATION_AGE_MS)..(nowMs + MAX_FUTURE_SKEW_MS)) {
            occurredAt
        } else {
            nowMs
        }

        /** 同一 pendingPayment.id 始终映射至同一正整数通知 ID，便于原地更新与撤回。 */
        fun notificationIdFor(paymentId: String): Int =
            NOTIFICATION_ID_BASE + Math.floorMod(paymentId.hashCode(), NOTIFICATION_ID_MODULO)

        internal fun requestCodeFor(notificationId: Int, offset: Int): Int =
            notificationId * 4 + offset

        /**
         * 纯函数构造通知展示文案，供 JVM 单元测试校验锁屏脱敏与正文拼接。
         */
        internal fun composeNotificationCopy(
            publicTitle: String,
            publicText: String,
            typeText: String,
            formattedAmount: String,
            flagPrefix: String?,
            merchantDisplay: String?,
            categoryName: String?,
            channelLabel: String,
            needsManualReview: Boolean,
            needsManualReviewHint: String,
            tapHint: String,
        ): PaymentNotificationCopy {
            val baseTitle = "$typeText $formattedAmount"
            val privateTitle = if (flagPrefix.isNullOrBlank()) baseTitle else "$flagPrefix · $baseTitle"
            val detailParts = buildList {
                if (!merchantDisplay.isNullOrBlank()) add(merchantDisplay)
                if (!categoryName.isNullOrBlank()) add(categoryName)
                if (isEmpty() && channelLabel.isNotBlank()) add(channelLabel)
            }
            val summaryLine = detailParts.joinToString(" · ")
            val privateText = if (needsManualReview) {
                if (summaryLine.isNotEmpty()) "$summaryLine · $needsManualReviewHint" else needsManualReviewHint
            } else {
                if (summaryLine.isNotEmpty()) "$summaryLine · $tapHint" else tapHint
            }
            return PaymentNotificationCopy(
                publicTitle = publicTitle,
                publicText = publicText,
                privateTitle = privateTitle,
                privateText = privateText,
            )
        }
    }
}
