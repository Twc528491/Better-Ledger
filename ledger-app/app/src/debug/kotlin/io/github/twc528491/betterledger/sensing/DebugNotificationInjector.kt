package io.github.twc528491.betterledger.sensing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import java.util.concurrent.atomic.AtomicLong

/**
 * 仅 Debug 构建可见的伪造通知注入器（位于 `src/debug/`，release 构建零代码进入）。
 *
 * 用于解决模拟器中 `adb shell cmd notification post` 来源包名为 shell 的限制：
 * 直接构造带模拟包名的 [RawPaymentSignal] 并走完整白名单 + 动账三重预过滤 + 实时解析/匹配/预测或采样管线。
 */
object DebugNotificationInjector {

    const val ACTION_INJECT_SIGNAL = "io.github.twc528491.betterledger.debug.INJECT_NOTIFICATION_SIGNAL"
    const val EXTRA_PRESET = "preset"
    const val EXTRA_SCENARIO = "scenario"
    const val EXTRA_PACKAGE_NAME = "package_name"
    const val EXTRA_CHANNEL_ID = "channel_id"
    const val EXTRA_TITLE = "title"
    const val EXTRA_TEXT = "text"
    const val EXTRA_BIG_TEXT = "big_text"
    const val EXTRA_SUB_TEXT = "sub_text"
    const val EXTRA_POST_TIME = "post_time"

    /** 其余文字字段（多行文本 / 消息 / 摘要）：`adb shell am broadcast … --esa lines "第一行,第二行"`。 */
    const val EXTRA_LINES = "lines"
    const val SOURCE_TAG_DEBUG = "debug_injector"

    private const val THIRTY_DAYS_MS = 30L * 24L * 60L * 60L * 1000L
    private val keySequence = AtomicLong(1L)

    enum class DebugPreset(val expectedAccepted: Boolean) {
        WECHAT_REAL_PAYMENT(expectedAccepted = true),
        WECHAT_SPOOFED_FRIEND_CHAT(expectedAccepted = false),
        WECHAT_SPOOFED_GROUP_CHAT(expectedAccepted = false),
        SMS_VERIFICATION_CODE(expectedAccepted = false),
        BANK_TRANSACTION_SMS(expectedAccepted = true),
        BANK_APP_TRANSACTION(expectedAccepted = true),
        ALIPAY_REAL_PAYMENT(expectedAccepted = true),
        UNIONPAY_REAL_PAYMENT(expectedAccepted = true),
        NON_WHITELISTED_APP(expectedAccepted = false),
    }

    /**
     * 阶段 3 实时支付感应端到端验收场景（一键投递单条或成对信号）。
     */
    enum class DebugScenario {
        REGULAR_EXPENSE,
        SUSPECTED_DUPLICATE_PAIR,
        CROSS_SOURCE_MERGE_PAIR,
        WITHDRAWAL_TRANSFER,
        REFUND,
        EARLY_TIME_EXPENSE,
    }

    fun buildPresetSignal(
        preset: DebugPreset,
        now: Long = System.currentTimeMillis(),
    ): RawPaymentSignal = when (preset) {
        DebugPreset.WECHAT_REAL_PAYMENT -> RawPaymentSignal(
            packageName = "com.tencent.mm",
            channelId = "message_channel_new_id",
            title = "微信支付",
            text = "微信支付凭证：已支付¥38.50，收款方：星巴克（静安店），订单号42000020261212998877665544",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.tencent.mm|1001|debug_wx|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.WECHAT_SPOOFED_FRIEND_CHAT -> RawPaymentSignal(
            packageName = "com.tencent.mm",
            channelId = "message_channel_new_id",
            title = "微信支付",
            text = "晚上一起吃饭吗？帮我带2瓶水",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.tencent.mm|1002|debug_spoof_friend|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.WECHAT_SPOOFED_GROUP_CHAT -> RawPaymentSignal(
            packageName = "com.tencent.mm",
            channelId = "message_channel_new_id",
            title = "微信支付",
            text = "[2条]张三: 刚在楼下付款¥28.50",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.tencent.mm|1003|debug_spoof_group|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.SMS_VERIFICATION_CODE -> RawPaymentSignal(
            packageName = "com.android.mms",
            channelId = "sms_default",
            title = "95555",
            text = "【招商银行】验证码884210，您正在进行尾号1234银行卡金额¥199.00的支付验证，5分钟内有效，请勿泄露。",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.android.mms|1004|debug_otp|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.BANK_TRANSACTION_SMS -> RawPaymentSignal(
            packageName = "com.android.mms",
            channelId = "sms_default",
            title = "95555",
            text = "【招商银行】您卡号6222021234567891234储蓄卡于12月12日14:20快捷支付消费人民币68.00元，商户：全家便利店，联系电话13812345678，可用余额3200.50元。",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.android.mms|1005|debug_bank_sms|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.BANK_APP_TRANSACTION -> RawPaymentSignal(
            packageName = "cmb.pb",
            channelId = "cmb_trade_notice",
            title = "招商银行动账通知",
            text = "您尾号8899的借记卡支出¥128.00，收款人：张三，流水号202612120001122334455",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|cmb.pb|1006|debug_bank_app|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.ALIPAY_REAL_PAYMENT -> RawPaymentSignal(
            packageName = "com.eg.android.AlipayGphone",
            channelId = "alipay_payment_notice",
            title = "支付宝付款成功",
            text = "您已向瑞幸咖啡付款29.90元，订单号2026121222001488776655443322",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.eg.android.AlipayGphone|1007|debug_alipay|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.UNIONPAY_REAL_PAYMENT -> RawPaymentSignal(
            packageName = "com.unionpay",
            channelId = "unionpay_notice",
            title = "云闪付动账提醒",
            text = "您尾号5678银行卡消费CNY 45.00，商户：盒马鲜生",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.unionpay|1008|debug_unionpay|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )

        DebugPreset.NON_WHITELISTED_APP -> RawPaymentSignal(
            packageName = "com.example.untrusted.chat",
            channelId = "default",
            title = "微信支付",
            text = "已支付¥99.00",
            bigText = null,
            subText = null,
            postTime = now,
            notificationKey = "0|com.example.untrusted.chat|1009|debug_untrusted|10000",
            sourceTag = SOURCE_TAG_DEBUG,
        )
    }

    /**
     * 构造阶段 3 端到端测试信号（每条赋予递增唯一 `notificationKey`，便于反复点击验证）。
     */
    fun buildScenarioSignals(
        scenario: DebugScenario,
        now: Long = System.currentTimeMillis(),
    ): List<RawPaymentSignal> {
        fun nextKey(pkg: String, tag: String): String =
            "0|$pkg|${keySequence.getAndIncrement()}|debug_$tag|10000"

        return when (scenario) {
            DebugScenario.REGULAR_EXPENSE -> listOf(
                RawPaymentSignal(
                    packageName = "com.tencent.mm",
                    channelId = "message_channel_new_id",
                    title = "微信支付",
                    text = "微信支付凭证：已支付¥32.50，收款方：星巴克（静安店）",
                    postTime = now,
                    notificationKey = nextKey("com.tencent.mm", "regular"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
            )

            DebugScenario.SUSPECTED_DUPLICATE_PAIR -> listOf(
                RawPaymentSignal(
                    packageName = "com.tencent.mm",
                    channelId = "message_channel_new_id",
                    title = "微信支付",
                    text = "微信支付凭证：已支付¥18.00，收款方：瑞幸咖啡（南京西路店）",
                    postTime = now,
                    notificationKey = nextKey("com.tencent.mm", "dup1"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
                RawPaymentSignal(
                    packageName = "com.tencent.mm",
                    channelId = "message_channel_new_id",
                    title = "微信支付",
                    text = "微信支付凭证：已支付¥18.00，收款方：瑞幸咖啡（南京西路店）",
                    postTime = now + 15_000L,
                    notificationKey = nextKey("com.tencent.mm", "dup2"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
            )

            DebugScenario.CROSS_SOURCE_MERGE_PAIR -> listOf(
                RawPaymentSignal(
                    packageName = "com.tencent.mm",
                    channelId = "message_channel_new_id",
                    title = "微信支付",
                    text = "微信支付凭证：已支付¥68.00，收款方：全家便利店",
                    postTime = now,
                    notificationKey = nextKey("com.tencent.mm", "cross_wx"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
                RawPaymentSignal(
                    packageName = "com.android.mms",
                    channelId = "sms_default",
                    title = "95555",
                    text = "【招商银行】您尾号1234储蓄卡快捷支付消费人民币68.00元，商户：微信支付，可用余额3200.50元。",
                    postTime = now + 8_000L,
                    notificationKey = nextKey("com.android.mms", "cross_sms"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
            )

            DebugScenario.WITHDRAWAL_TRANSFER -> listOf(
                RawPaymentSignal(
                    packageName = "com.tencent.mm",
                    channelId = "message_channel_new_id",
                    title = "微信支付",
                    text = "零钱提现到尾号1234银行卡¥500.00，预计2小时内到账",
                    postTime = now,
                    notificationKey = nextKey("com.tencent.mm", "withdraw"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
            )

            DebugScenario.REFUND -> listOf(
                RawPaymentSignal(
                    packageName = "com.eg.android.AlipayGphone",
                    channelId = "alipay_payment_notice",
                    title = "支付宝退款通知",
                    text = "您收到一笔退款29.90元，商户：瑞幸咖啡，已退回原支付账户",
                    postTime = now,
                    notificationKey = nextKey("com.eg.android.AlipayGphone", "refund"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
            )

            DebugScenario.EARLY_TIME_EXPENSE -> listOf(
                RawPaymentSignal(
                    packageName = "com.unionpay",
                    channelId = "unionpay_notice",
                    title = "云闪付动账提醒",
                    text = "您尾号5678银行卡消费CNY 52.00，商户：盒马鲜生",
                    postTime = now - THIRTY_DAYS_MS,
                    notificationKey = nextKey("com.unionpay", "early"),
                    sourceTag = SOURCE_TAG_DEBUG,
                ),
            )
        }
    }

    /**
     * 通过应用运行时的完整监听管线注入一条自定义伪造信号。
     */
    fun inject(context: Context, signal: RawPaymentSignal): SignalProcessResult =
        PaymentNotificationListenerService.processSignal(context.applicationContext, signal)

    /**
     * 通过应用运行时的完整监听管线注入一条预置用例。
     */
    fun injectPreset(
        context: Context,
        preset: DebugPreset,
        now: Long = System.currentTimeMillis(),
    ): SignalProcessResult = inject(context, buildPresetSignal(preset, now))

    /**
     * 通过应用运行时的完整监听管线注入一个阶段 3 验收场景（单条或成对信号）。
     */
    fun injectScenario(
        context: Context,
        scenario: DebugScenario,
        now: Long = System.currentTimeMillis(),
    ): List<SignalProcessResult> =
        buildScenarioSignals(scenario, now).map { signal -> inject(context, signal) }

    /**
     * 依次注入标准验收套件（真实微信支付、伪装好友/群聊天、短信验证码、银行动账短信、支付宝付款等）。
     */
    fun injectStandardVerificationSuite(
        context: Context,
        now: Long = System.currentTimeMillis(),
    ): List<Pair<DebugPreset, SignalProcessResult>> =
        DebugPreset.entries.mapIndexed { index, preset ->
            preset to injectPreset(context, preset, now + index * 1000L)
        }

    /**
     * 使用指定 [PaymentNotificationPipeline] 注入信号（供无 Android Context 的 JVM 单测使用）。
     */
    fun injectWithPipeline(
        pipeline: PaymentNotificationPipeline,
        signal: RawPaymentSignal,
    ): SignalProcessResult = pipeline.processSignal(signal)

    fun injectPresetWithPipeline(
        pipeline: PaymentNotificationPipeline,
        preset: DebugPreset,
        now: Long = System.currentTimeMillis(),
    ): SignalProcessResult = pipeline.processSignal(buildPresetSignal(preset, now))
}

/**
 * 仅 Debug 可用的广播注入接收器，供阶段 2B/3 在 `src/debug/AndroidManifest.xml` 中注册，
 * 支持通过 `adb shell am broadcast` 在模拟器直接触发伪造通知管线验收。
 */
class DebugNotificationBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != DebugNotificationInjector.ACTION_INJECT_SIGNAL) return

        val scenarioName = intent.getStringExtra(DebugNotificationInjector.EXTRA_SCENARIO)
        if (!scenarioName.isNullOrBlank()) {
            val scenario = runCatching {
                DebugNotificationInjector.DebugScenario.valueOf(scenarioName.trim().uppercase())
            }.getOrNull() ?: return
            val results = DebugNotificationInjector.injectScenario(context, scenario)
            if (isOrderedBroadcast) {
                val acceptedCount = results.count { it.decision.accepted }
                resultData = "scenario=${scenario.name},count=${results.size},accepted=$acceptedCount"
            }
            return
        }

        val presetName = intent.getStringExtra(DebugNotificationInjector.EXTRA_PRESET)
        val result = if (!presetName.isNullOrBlank()) {
            val preset = runCatching {
                DebugNotificationInjector.DebugPreset.valueOf(presetName.trim().uppercase())
            }.getOrNull() ?: return
            DebugNotificationInjector.injectPreset(context, preset)
        } else {
            val packageName = intent.getStringExtra(DebugNotificationInjector.EXTRA_PACKAGE_NAME)
                ?.takeIf { it.isNotBlank() } ?: return
            val signal = RawPaymentSignal(
                packageName = packageName,
                channelId = intent.getStringExtra(DebugNotificationInjector.EXTRA_CHANNEL_ID),
                title = intent.getStringExtra(DebugNotificationInjector.EXTRA_TITLE),
                text = intent.getStringExtra(DebugNotificationInjector.EXTRA_TEXT),
                bigText = intent.getStringExtra(DebugNotificationInjector.EXTRA_BIG_TEXT),
                subText = intent.getStringExtra(DebugNotificationInjector.EXTRA_SUB_TEXT),
                postTime = intent.getLongExtra(
                    DebugNotificationInjector.EXTRA_POST_TIME,
                    System.currentTimeMillis(),
                ),
                notificationKey = null,
                sourceTag = DebugNotificationInjector.SOURCE_TAG_DEBUG,
                extraLines = intent.getStringArrayExtra(DebugNotificationInjector.EXTRA_LINES)?.toList().orEmpty(),
            )
            DebugNotificationInjector.inject(context, signal)
        }

        if (isOrderedBroadcast) {
            resultData = "accepted=${result.decision.accepted}" +
                ",category=${result.decision.category?.name ?: "NONE"}" +
                ",reason=${result.decision.rejectionReason?.name ?: "NONE"}" +
                ",sampling=${result.samplingModeEnabled}" +
                ",recorded=${result.recordedSampleId != null}"
        }
    }
}
