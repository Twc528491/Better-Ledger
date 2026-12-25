package io.github.twc528491.betterledger.sensing

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.repository.PendingPaymentValidation
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActivity
import io.github.twc528491.betterledger.ui.quickadd.QuickAddOutcome
import io.github.twc528491.betterledger.util.LocaleContext
import io.github.twc528491.betterledger.util.Money

/** 一笔待确认账单的通知可以做什么。 */
enum class PaymentNotificationKind {
    /** 信息齐全：按钮直接按预测记账。 */
    CONFIRM,

    /** 只差分类：按钮打开小窗选择分类。 */
    CHOOSE_CATEGORY,

    /** 疑似重复、跨源合并、退款、早于账户起始日期等：须在小窗核对。 */
    REVIEW,
    ;

    companion object {
        fun of(validation: PendingPaymentValidation): PaymentNotificationKind = when {
            validation.canAutoConfirm -> CONFIRM
            validation.lacksOnlyCategory -> CHOOSE_CATEGORY
            else -> REVIEW
        }
    }
}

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
 * 2. 解锁后展示金额、商户（如有）、预测分类与分类图标，按钮写明会记成什么（「记为 餐饮 / 午餐」）；
 *    猜不出分类或需要核对时按钮改为打开小窗（见 [PaymentNotificationKind]），另有「忽略」，
 *    所有快捷动作均配置 `setAuthenticationRequired(true)`（Android 12+ 强制解锁后才执行）；
 * 3. 点击通知本体直达独立透明小窗 [QuickAddActivity]，绝不拉起 `MainActivity`；
 * 4. 绝不展示账户余额、本月支出或任何历史账单，绝不输出原始通知日志。
 */
class PaymentNotificationPresenter(context: Context) {

    private val appContext = context.applicationContext

    fun ensureChannel() = ensureChannel(
        CHANNEL_ID,
        NotificationManager.IMPORTANCE_HIGH,
        R.string.notif_payment_channel_name,
        R.string.notif_payment_channel_desc,
    )

    /**
     * 悬浮胶囊消失后补的通知用单独的低重要性渠道。只在通知上设“静音”不够：
     * 同一渠道有两条以上时，系统自动生成的分组摘要仍会按渠道的重要性弹出横幅。
     */
    private fun ensureQuietChannel() = ensureChannel(
        QUIET_CHANNEL_ID,
        NotificationManager.IMPORTANCE_LOW,
        R.string.notif_payment_quiet_channel_name,
        R.string.notif_payment_quiet_channel_desc,
    )

    private fun ensureChannel(id: String, importance: Int, @StringRes nameRes: Int, @StringRes descriptionRes: Int) {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val localized = LocaleContext.of(appContext)
        val existing = manager.getNotificationChannel(id)
        val name = localized.getString(nameRes)
        val description = localized.getString(descriptionRes)
        if (existing != null) {
            if (existing.name != name || existing.description != description) {
                existing.name = name
                existing.description = description
                manager.createNotificationChannel(existing)
            }
            return
        }
        val channel = NotificationChannel(id, name, importance).apply {
            this.description = description
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * 发送或更新待确认账单通知。
     *
     * @param category 预测的分类（用于大图标），[categoryLabel] 为其“父 / 子”名称；没有预测时为 null。
     * @param alertAgain 更新已弹出的通知时是否再次提醒；用户自己点了按钮后的更新不再响。
     * @param silent 不响也不弹横幅：悬浮胶囊已经提醒过，通知只作为之后的入口。
     */
    @SuppressLint("MissingPermission")
    fun show(
        payment: PendingPayment,
        kind: PaymentNotificationKind,
        category: Category?,
        categoryLabel: String?,
        alertAgain: Boolean = true,
        silent: Boolean = false,
        categoryColorSlots: Map<String, Int> = emptyMap(),
    ): Boolean {
        if (!SensingPermissions.hasPostNotificationsPermission(appContext)) return false
        if (silent) ensureQuietChannel() else ensureChannel()
        val channelId = if (silent) QUIET_CHANNEL_ID else CHANNEL_ID

        val localized = LocaleContext.of(appContext)
        val copy = buildCopy(payment, categoryLabel, kind, localized)
        val notificationId = notificationIdFor(payment.id)
        val contentIntent = buildQuickAddPendingIntent(payment.id, notificationId)

        val primaryAction = when (kind) {
            PaymentNotificationKind.CONFIRM -> action(
                localized.getString(
                    R.string.notif_payment_action_record,
                    categoryLabel ?: localized.getString(R.string.type_transfer),
                ),
                buildActionPendingIntent(
                    action = NotificationActionReceiver.ACTION_QUICK_CONFIRM,
                    paymentId = payment.id,
                    requestCode = requestCodeFor(notificationId, REQUEST_OFFSET_CONFIRM),
                ),
            )
            PaymentNotificationKind.CHOOSE_CATEGORY ->
                action(localized.getString(R.string.notif_payment_action_choose_category), contentIntent)
            PaymentNotificationKind.REVIEW ->
                action(localized.getString(R.string.notif_payment_action_open_quick_add), contentIntent)
        }
        val dismissAction = action(
            localized.getString(R.string.notif_payment_action_dismiss),
            buildActionPendingIntent(
                action = NotificationActionReceiver.ACTION_DISMISS,
                paymentId = payment.id,
                requestCode = requestCodeFor(notificationId, REQUEST_OFFSET_DISMISS),
            ),
        )

        val notification = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            // 图标画不出来不影响通知本身。
            .setLargeIcon(category?.let { runCatching { CategoryIconBitmap.render(appContext, it, categoryColorSlots) }.getOrNull() })
            .setContentTitle(copy.privateTitle)
            .setContentText(copy.privateText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.privateText))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildPublicVersion(copy, channelId))
            .setPriority(if (silent) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOnlyAlertOnce(!alertAgain)
            .setWhen(resolveNotificationWhen(payment.occurredAt))
            .setContentIntent(contentIntent)
            .addAction(primaryAction)
            .addAction(dismissAction)
            .build()

        return runCatching {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }

    /** “已记到 午餐”或“已忽略”，带“撤销”；几分钟后自己消失。 */
    @SuppressLint("MissingPermission")
    fun showResult(paymentId: String, categoryName: String?, isTransfer: Boolean, outcome: QuickAddOutcome): Boolean {
        if (!SensingPermissions.hasPostNotificationsPermission(appContext)) return false
        ensureQuietChannel()
        val localized = LocaleContext.of(appContext)
        val title = when {
            outcome == QuickAddOutcome.Ignored -> localized.getString(R.string.panel_ignored)
            isTransfer || categoryName == null -> localized.getString(R.string.panel_recorded_transfer)
            else -> localized.getString(R.string.capsule_recorded_to, categoryName)
        }
        val notificationId = notificationIdFor(paymentId)
        val undo = buildActionPendingIntent(
            NotificationActionReceiver.ACTION_UNDO, paymentId, requestCodeFor(notificationId, REQUEST_OFFSET_UNDO),
            transactionId = (outcome as? QuickAddOutcome.Recorded)?.transactionId,
        )
        val hidden = NotificationCompat.Builder(appContext, QUIET_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(localized.getString(R.string.app_name))
            .build()
        val notification = NotificationCompat.Builder(appContext, QUIET_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(hidden)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setTimeoutAfter(RESULT_TIMEOUT_MS)
            .addAction(action(localized.getString(R.string.action_undo), undo))
            .build()
        return runCatching {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }

    /** 所有按钮都要求先解锁（Android 12+）。 */
    private fun action(title: String, intent: PendingIntent): NotificationCompat.Action =
        NotificationCompat.Action.Builder(0, title, intent).setAuthenticationRequired(true).build()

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

    /** “支出”等类型名与“微信支付”等来源名，供胶囊与通知用同一套文字。 */
    fun typeLabel(type: TransactionType): String = LocaleContext.of(appContext).getString(typeLabelRes(type))

    fun channelLabel(channelKey: String): String =
        PaymentChannelLabels.displayName(LocaleContext.of(appContext), channelKey)

    fun reviewReason(payment: PendingPayment): String? =
        reviewReasonRes(payment)?.let { LocaleContext.of(appContext).getString(it) }

    private fun buildCopy(
        payment: PendingPayment,
        categoryLabel: String?,
        kind: PaymentNotificationKind,
        localizedContext: Context,
    ): PaymentNotificationCopy {
        val typeText = localizedContext.getString(typeLabelRes(payment.predictedType))
        val flagPrefix = reviewReasonRes(payment)?.let(localizedContext::getString)
        val predictionText = when {
            payment.predictedType == TransactionType.TRANSFER -> null
            categoryLabel == null -> localizedContext.getString(R.string.prediction_none)
            else -> localizedContext.getString(R.string.prediction_category, categoryLabel)
        }
        return composeNotificationCopy(
            publicTitle = localizedContext.getString(R.string.notif_payment_public_title),
            publicText = localizedContext.getString(R.string.notif_payment_public_text),
            typeText = typeText,
            formattedAmount = Money.formatWithCurrency(payment.amount, payment.currency),
            flagPrefix = flagPrefix,
            merchantDisplay = merchantDisplay(payment),
            predictionText = predictionText,
            channelLabel = PaymentChannelLabels.displayName(localizedContext, payment.channelKey),
            reviewHint = localizedContext.getString(R.string.notif_payment_needs_review_text)
                .takeIf { kind == PaymentNotificationKind.REVIEW },
        )
    }

    private fun buildPublicVersion(copy: PaymentNotificationCopy, channelId: String): Notification =
        NotificationCompat.Builder(appContext, channelId)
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
        transactionId: String? = null,
    ): PendingIntent {
        val intent = Intent(appContext, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationActionReceiver.EXTRA_PAYMENT_ID, paymentId)
            putExtra(NotificationActionReceiver.EXTRA_TRANSACTION_ID, transactionId)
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
        private const val QUIET_CHANNEL_ID = "payment_sensing_quiet"

        private const val NOTIFICATION_ID_BASE = 20_000
        private const val NOTIFICATION_ID_MODULO = 400_000
        private const val REQUEST_OFFSET_CONTENT = 0
        private const val REQUEST_OFFSET_CONFIRM = 1
        private const val REQUEST_OFFSET_DISMISS = 2
        private const val REQUEST_OFFSET_UNDO = 3
        private const val RESULT_TIMEOUT_MS = 5 * 60_000L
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

        internal fun merchantDisplay(payment: PendingPayment): String? =
            payment.rawMerchant?.let { MerchantNameNormalizer.clean(it) ?: it.trim().takeIf(String::isNotEmpty) }

        @StringRes
        private fun typeLabelRes(type: TransactionType): Int = when (type) {
            TransactionType.EXPENSE -> R.string.type_expense
            TransactionType.INCOME -> R.string.type_income
            TransactionType.TRANSFER -> R.string.type_transfer
        }

        @StringRes
        private fun reviewReasonRes(payment: PendingPayment): Int? = when {
            payment.isSuspectedDuplicate -> R.string.notif_payment_flag_duplicate
            payment.isCrossSourceMerged -> R.string.notif_payment_flag_merged
            payment.isRefund -> R.string.notif_payment_flag_refund
            else -> null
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
            /** “预测：餐饮 / 午餐”或“未能预测分类”；转账没有分类，为 null。 */
            predictionText: String?,
            /** 既没有商户也没有分类时用来源兜底，避免正文为空。 */
            channelLabel: String,
            /** 需要在小窗核对时附在末尾的说明。 */
            reviewHint: String?,
        ): PaymentNotificationCopy {
            val baseTitle = "$typeText $formattedAmount"
            val privateTitle = if (flagPrefix.isNullOrBlank()) baseTitle else "$flagPrefix · $baseTitle"
            val details = listOfNotNull(merchantDisplay, predictionText).filter { it.isNotBlank() }
                .ifEmpty { listOf(channelLabel) }
            val privateText = (details + listOfNotNull(reviewHint)).filter { it.isNotBlank() }.joinToString(" · ")
            return PaymentNotificationCopy(
                publicTitle = publicTitle,
                publicText = publicText,
                privateTitle = privateTitle,
                privateText = privateText,
            )
        }
    }
}
