package io.github.twc528491.betterledger.sensing

import android.app.Notification
import android.content.Context
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.NotificationWhitelist
import io.github.twc528491.betterledger.domain.sensing.PrefilterDecision
import io.github.twc528491.betterledger.domain.sensing.PrefilterRejectionReason
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import io.github.twc528491.betterledger.domain.sensing.SamplePrefilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 通知信号处理结果（不包含任何原始通知内容，可安全用于状态展示、单测与调试反馈）。
 */
data class SignalProcessResult(
    val decision: PrefilterDecision,
    val samplingModeEnabled: Boolean,
    val recordedSampleId: String? = null,
)

/**
 * 支付通知核心处理管线（纯逻辑，供 [PaymentNotificationListenerService]、Debug 注入与 JVM 单测复用）。
 *
 * 隐私与安全红线：
 * 1. 入口第一时间校验 [NotificationWhitelist]，非白名单包名立即丢弃；
 * 2. 通过 [SamplePrefilter] 动账三重预过滤的通知 **一律** 交给 [onFormalSignal] 做正式识别，
 *    与采样模式开关无关（采样只是额外保存一份脱敏样本，不再阻断识别）；
 * 3. 采样模式默认关闭；关闭时绝不落盘原始通知文本、绝不打印包含通知内容的日志；
 * 4. [diagnostics] 只记录次数、来源大类与拒绝原因枚举，绝不记录通知内容。
 */
class PaymentNotificationPipeline(
    private val isSamplingModeEnabled: () -> Boolean,
    private val sampleCollector: SampleCollector,
    private val prefilter: SamplePrefilter = SamplePrefilter,
    private val onFormalSignal: ((RawPaymentSignal, NotificationSourceCategory) -> Unit)? = null,
    private val diagnostics: SensingDiagnostics? = null,
) {
    fun processSignal(signal: RawPaymentSignal): SignalProcessResult {
        if (!NotificationWhitelist.isWhitelisted(signal.packageName)) {
            return SignalProcessResult(
                decision = PrefilterDecision(
                    accepted = false,
                    category = null,
                    rejectionReason = PrefilterRejectionReason.NOT_WHITELISTED,
                ),
                samplingModeEnabled = isSamplingModeEnabled(),
            )
        }

        diagnostics?.recordReceived(NotificationWhitelist.classify(signal.packageName))

        val samplingEnabled = isSamplingModeEnabled()
        val decision = prefilter.evaluate(signal)
        if (!decision.accepted || decision.category == null) {
            decision.rejectionReason?.let { diagnostics?.recordPrefilterRejected(it) }
            return SignalProcessResult(
                decision = decision,
                samplingModeEnabled = samplingEnabled,
            )
        }

        // 正式识别：无论采样开关如何都照常进行。严禁落盘原始通知文本，严禁输出原始通知日志。
        onFormalSignal?.invoke(signal, decision.category)

        if (!samplingEnabled) {
            return SignalProcessResult(
                decision = decision,
                samplingModeEnabled = false,
                recordedSampleId = null,
            )
        }

        // 诊断采样：额外保存一份脱敏样本；写盘失败只影响采样，不影响上面已经交出的正式识别。
        val recorded = sampleCollector.record(signal, decision.category)
        return SignalProcessResult(
            decision = decision,
            samplingModeEnabled = true,
            recordedSampleId = recorded.id,
        )
    }
}

/**
 * 系统通知监听服务：仅负责在白名单入口快速筛选支付/银行/短信通知，提取 [RawPaymentSignal]
 * 后交由后台线程执行 [processSignal]。
 *
 * 注意：禁止在此类中输出包含通知标题、正文或 key 的任何日志。
 */
class PaymentNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val diagnostics: SensingDiagnostics get() = SensingDiagnostics.shared

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return

        // 入口第一时间校验白名单包名，非白名单立即丢弃（不读取 extras）。
        val packageName = statusBarNotification.packageName
        if (!NotificationWhitelist.isWhitelisted(packageName)) return

        // 跳过常驻通知（如音乐播放、后台运行提示等），但计入诊断，方便发现「通知被标成常驻」的机型。
        if (statusBarNotification.isOngoing) {
            diagnostics.recordReceived(NotificationWhitelist.classify(packageName))
            diagnostics.recordOngoingSkipped()
            return
        }

        val signal = extractSignal(statusBarNotification)
        serviceScope.launch {
            // 兜底捕获 I/O（如磁盘满）等异常，避免监听服务崩溃，且绝不输出原始通知日志；
            // 异常只以类名计入诊断，方便在「自动记账」页看到处理是否出错。
            diagnostics.guard { processSignal(signal) }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        diagnostics.onListenerConnected()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        diagnostics.onListenerDisconnected()
    }

    /**
     * 核心信号处理入口，复用共享管线，供系统回调、Debug 注入与测试统一调用。
     */
    fun processSignal(signal: RawPaymentSignal): SignalProcessResult =
        processSignal(applicationContext, signal)

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private val runtimeLock = Any()

        @Volatile
        private var configuredCollector: SampleCollector? = null

        @Volatile
        private var fallbackCollector: SampleCollector? = null

        @Volatile
        private var samplingModeProvider: () -> Boolean = { false }

        @Volatile
        private var formalSignalHandler: ((RawPaymentSignal, NotificationSourceCategory) -> Unit)? = null

        /**
         * 由阶段 2B `AppContainer` 在应用启动时注入 [SampleCollector] 与采样开关读取器（默认关闭）。
         */
        fun configure(
            sampleCollector: SampleCollector,
            isSamplingModeEnabled: () -> Boolean,
            onFormalSignal: ((RawPaymentSignal, NotificationSourceCategory) -> Unit)? = null,
        ) = synchronized(runtimeLock) {
            configuredCollector = sampleCollector
            samplingModeProvider = isSamplingModeEnabled
            formalSignalHandler = onFormalSignal
        }

        /**
         * 仅用于更新采样模式开关读取器（供测试或设置联动使用）。
         */
        fun setSamplingModeProvider(provider: () -> Boolean) = synchronized(runtimeLock) {
            samplingModeProvider = provider
        }

        /**
         * 获取当前生效的 [SampleCollector] 实例（若未通过 [configure] 注入，则使用私有目录默认实例）。
         */
        fun getSampleCollector(context: Context): SampleCollector {
            configuredCollector?.let { return it }
            return synchronized(runtimeLock) {
                configuredCollector ?: fallbackCollector ?: SampleCollector.fromContext(context).also {
                    fallbackCollector = it
                }
            }
        }

        /**
         * 统一信号处理入口：供服务回调与 `src/debug` 调试注入复用同一白名单 + 预过滤 + 采集管线。
         */
        fun processSignal(context: Context, signal: RawPaymentSignal): SignalProcessResult {
            val collector = getSampleCollector(context)
            val pipeline = PaymentNotificationPipeline(
                isSamplingModeEnabled = samplingModeProvider,
                sampleCollector = collector,
                onFormalSignal = formalSignalHandler,
                diagnostics = SensingDiagnostics.shared,
            )
            return pipeline.processSignal(signal)
        }

        internal fun resetRuntimeForTests() = synchronized(runtimeLock) {
            configuredCollector = null
            fallbackCollector = null
            samplingModeProvider = { false }
            formalSignalHandler = null
        }

        internal fun extractSignal(sbn: StatusBarNotification): RawPaymentSignal {
            val notification = sbn.notification
            val extras = notification?.extras
            return RawPaymentSignal(
                packageName = sbn.packageName.orEmpty(),
                channelId = notification?.channelId,
                title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
                subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
                postTime = sbn.postTime,
                notificationKey = sbn.key,
                sourceTag = sbn.tag,
                extraLines = extras?.let(::extraLinesOf).orEmpty(),
            )
        }

        /**
         * 多行文本、消息列表与摘要。各厂商填写不规范，读取失败时当作没有这些字段。
         * 消息保留“发送者: 内容”的形式，使微信聊天检查对它同样有效。
         */
        private fun extraLinesOf(extras: Bundle): List<String> = runCatching {
            buildList {
                extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it?.toString()) }
                @Suppress("DEPRECATION")
                extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.forEach { message ->
                    val bundle = message as? Bundle ?: return@forEach
                    val text = bundle.getCharSequence("text")?.toString() ?: return@forEach
                    val sender = bundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
                    add(if (sender.isEmpty()) text else "$sender: $text")
                }
                add(extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString())
            }
                .filterNotNull()
                .filter { it.isNotBlank() }
                .takeLast(MAX_EXTRA_LINES)
                .map { it.take(MAX_EXTRA_LINE_LENGTH) }
        }.getOrDefault(emptyList())

        private const val MAX_EXTRA_LINES = 20
        private const val MAX_EXTRA_LINE_LENGTH = 500
    }
}
