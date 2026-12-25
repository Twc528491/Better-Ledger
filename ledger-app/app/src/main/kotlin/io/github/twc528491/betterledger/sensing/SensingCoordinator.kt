package io.github.twc528491.betterledger.sensing

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BalanceCheckpointRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.PendingPaymentDraft
import io.github.twc528491.betterledger.data.repository.PendingPaymentRepository
import io.github.twc528491.betterledger.data.repository.PendingPaymentValidation
import io.github.twc528491.betterledger.data.repository.TagRepository
import io.github.twc528491.betterledger.data.repository.TransactionDraft
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.data.repository.toDomain
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.prediction.CategoryPrediction
import io.github.twc528491.betterledger.domain.prediction.CategoryPredictor
import io.github.twc528491.betterledger.domain.prediction.ChannelAccountMappingSnapshot
import io.github.twc528491.betterledger.domain.prediction.MerchantAliasSnapshot
import io.github.twc528491.betterledger.domain.prediction.MerchantCategoryLinkSnapshot
import io.github.twc528491.betterledger.domain.prediction.PredictionInput
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.domain.sensing.ParseIgnoreReason
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import io.github.twc528491.betterledger.domain.sensing.PaymentEventFlag
import io.github.twc528491.betterledger.domain.sensing.PaymentEventMatcher
import io.github.twc528491.betterledger.domain.sensing.PaymentMatchAction
import io.github.twc528491.betterledger.domain.sensing.PaymentMatchDecision
import io.github.twc528491.betterledger.domain.sensing.PaymentParseResult
import io.github.twc528491.betterledger.domain.sensing.PaymentParser
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import io.github.twc528491.betterledger.domain.sensing.RecentPaymentCandidate
import io.github.twc528491.betterledger.sensing.capsule.CapsuleActions
import io.github.twc528491.betterledger.sensing.capsule.CapsuleChoice
import io.github.twc528491.betterledger.sensing.capsule.CapsuleHost
import io.github.twc528491.betterledger.sensing.capsule.CapsuleItem
import io.github.twc528491.betterledger.sensing.capsule.CapsuleRecordResult
import io.github.twc528491.betterledger.sensing.capsule.NoCapsuleHost
import io.github.twc528491.betterledger.sensing.capsule.PaymentCapsuleController
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActivity
import io.github.twc528491.betterledger.ui.quickadd.QuickAddCategories
import io.github.twc528491.betterledger.ui.quickadd.QuickAddDeps
import io.github.twc528491.betterledger.ui.quickadd.QuickAddEditor
import io.github.twc528491.betterledger.ui.quickadd.QuickAddEditors
import io.github.twc528491.betterledger.ui.transaction.CategorySelection
import io.github.twc528491.betterledger.util.Money
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 支付感应相关系统权限状态快照（供自动记账权限引导页实时展示）。
 */
data class SensingPermissionStatus(
    val hasNotificationListenerAccess: Boolean,
    val hasPostNotificationsPermission: Boolean,
    /** “显示悬浮窗”，只有悬浮胶囊需要。 */
    val canDrawOverlays: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean,
    val requiresRestrictedSettingsGuide: Boolean,
    /** 「待确认账单」通知渠道当前的重要性；渠道还不存在时为 null。 */
    val paymentChannelImportance: Int? = null,
)

/**
 * 正式模式下单条支付通知的处理结果（零原始通知内容，可安全用于状态反馈与测试断言）。
 */
sealed interface FormalSignalOutcome {
    data object AutoBookkeepingDisabled : FormalSignalOutcome
    data class ParseIgnored(val reason: ParseIgnoreReason) : FormalSignalOutcome
    data object IgnoredSameNotification : FormalSignalOutcome
    data class Created(val paymentId: String, val flags: Set<String>) : FormalSignalOutcome
    data class CrossSourceMerged(val paymentId: String) : FormalSignalOutcome
}

/**
 * 通知快捷操作（“记为 …”）执行结果。
 */
sealed interface QuickConfirmResult {
    data class Confirmed(val transactionId: String) : QuickConfirmResult
    data object RequiresManualReview : QuickConfirmResult
    data object AlreadyHandled : QuickConfirmResult
}

/** 要为一笔待确认付款写入的账单；[draft] 里没有商家时按 [merchantText] 找到或新建。 */
data class PendingRecord(
    val draft: TransactionDraft,
    val merchantText: String? = null,
    /** 用户已同意把账户的初始时间提前到这笔账当天。 */
    val moveAccountStart: Boolean = false,
)

sealed interface PendingRecordResult {
    data class Recorded(val transactionId: String) : PendingRecordResult

    /** 已经在别处记账、忽略或删除；没有写入任何内容。 */
    data object AlreadyHandled : PendingRecordResult

    /** 没有写入任何内容，付款仍待确认。 */
    data class Failed(val error: Exception) : PendingRecordResult
}

private class MerchantLinkException(cause: Throwable) : Exception(cause)

/**
 * 内存中短暂保留的通知元信息（仅含非正文元数据，用于同通知重复回调防重与跨源合并补全；
 * 绝不持久化、绝不保存原始通知文本）。
 */
private data class RecentSignalMeta(
    val sourceCategory: NotificationSourceCategory,
    val cardLast4: String?,
    val bankName: String?,
    val sourceDisplayName: String?,
    val cleanedMerchant: String?,
    val patternKey: String?,
    val notificationKey: String?,
    val postTime: Long,
    val recordedAt: Long,
)

private data class SeenNotificationSignature(
    val notificationKey: String,
    val postTime: Long,
    val dedupFingerprint: String,
)

/**
 * 通知监听协调器：
 * - 将 [SettingsRepository] 中的自动记账开关与采样模式开关（默认均关闭）统一绑定到
 *   [PaymentNotificationListenerService]；
 * - 正式模式下执行 `PaymentParser → PaymentEventMatcher → pending_payment → CategoryPredictor → PaymentNotificationPresenter`
 *   闭环（零原始通知文本落盘、零包含原始通知的 Log）；
 * - 统一承载通知快捷操作（“记为 …”/「忽略」）与记账后记忆回写（`merchant_alias`、`channel_account_mapping`）；
 * - 封装通知使用权、通知发送权、电池优化状态检测与系统设置页跳转 Intent。
 */
class SensingCoordinator(
    private val context: Context,
    private val settings: SettingsRepository,
    val sampleCollector: SampleCollector,
    private val database: AppDatabase,
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val merchantRepository: MerchantRepository,
    private val transactionRepository: TransactionRepository,
    private val pendingPaymentRepository: PendingPaymentRepository,
    private val paymentParser: PaymentParser,
    private val paymentEventMatcher: PaymentEventMatcher,
    private val categoryPredictor: CategoryPredictor,
    val paymentNotificationPresenter: PaymentNotificationPresenter,
    tagRepository: TagRepository = TagRepository(database.tagDao()),
    balanceCheckpointRepository: BalanceCheckpointRepository = BalanceCheckpointRepository(database, transactionRepository),
    val diagnostics: SensingDiagnostics = SensingDiagnostics.shared,
    capsuleHost: CapsuleHost = NoCapsuleHost,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val samplingEnabledCache = AtomicBoolean(false)
    private val autoBookkeepingEnabledCache = AtomicBoolean(false)
    private val signalMutex = Mutex()
    private val actionMutex = Mutex()

    private val bannerScheduler = DelayedBannerScheduler(scope) { paymentId ->
        diagnostics.guard { postBannerIfStillPending(paymentId) }
    }

    /** 悬浮胶囊；只在主线程使用。 */
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val capsule = PaymentCapsuleController(
        scope = mainScope,
        host = capsuleHost,
        actions = object : CapsuleActions {
            override suspend fun record(paymentId: String, categoryId: String?): CapsuleRecordResult =
                withContext(Dispatchers.IO) { recordFromCapsule(paymentId, categoryId) }

            override suspend fun undo(paymentId: String, transactionId: String): Boolean =
                withContext(Dispatchers.IO) { undoConfirmation(paymentId, transactionId) }

            override suspend fun leaveNotification(paymentId: String, silent: Boolean) {
                withContext(Dispatchers.IO) {
                    diagnostics.guard { notifyIfStillPending(paymentId, silent) }
                }
            }

            override fun openDetails(paymentId: String, chosenCategoryId: String?) {
                diagnostics.guard {
                    appContext.startActivity(QuickAddActivity.createIntent(appContext, paymentId, chosenCategoryId))
                }
            }
        },
    )

    /** 正在处理的付款草稿，悬浮窗与小窗共用。 */
    val quickAddEditors: QuickAddEditors = run {
        val deps = QuickAddDeps(
            settings, ledgerRepository, accountRepository, categoryRepository, merchantRepository,
            tagRepository, balanceCheckpointRepository, pendingPaymentRepository,
        )
        QuickAddEditors { paymentId -> QuickAddEditor(paymentId, deps, this, mainScope) }
    }

    private val recentMetaByPaymentId = ConcurrentHashMap<String, RecentSignalMeta>()
    private val seenSignatures = ConcurrentHashMap<SeenNotificationSignature, Long>()

    val autoBookkeepingEnabled: Flow<Boolean> = settings.autoBookkeepingEnabled
    val notificationSamplingEnabled: Flow<Boolean> = settings.notificationSamplingEnabled
    val autoBookkeepingHintDismissed: Flow<Boolean> = settings.autoBookkeepingHintDismissed
    val paymentBannerDelaySeconds: Flow<Int> = settings.paymentBannerDelaySeconds
    val paymentCapsuleEnabled: Flow<Boolean> = settings.paymentCapsuleEnabled
    val samples: StateFlow<List<CapturedNotificationSample>> = sampleCollector.samples
    val pendingPayments: Flow<List<PendingPayment>> = pendingPaymentRepository.observePending()
    val pendingPaymentCount: Flow<Int> = pendingPaymentRepository.observePendingCount()

    init {
        PaymentNotificationListenerService.configure(
            sampleCollector = sampleCollector,
            isSamplingModeEnabled = { samplingEnabledCache.get() },
            onFormalSignal = { signal, _ ->
                scope.launch {
                    // 处理异常不再被静默吞掉：只以异常类名计入诊断（绝不记录通知内容），监听服务不会因此崩溃。
                    diagnostics.guard { diagnostics.recordFormalOutcome(processFormalSignal(signal)) }
                }
            },
        )
        scope.launch {
            settings.notificationSamplingEnabled.collect { enabled ->
                samplingEnabledCache.set(enabled)
            }
        }
        scope.launch {
            settings.autoBookkeepingEnabled.collect { enabled ->
                autoBookkeepingEnabledCache.set(enabled)
            }
        }
        scope.launch {
            diagnostics.guard { pendingPaymentRepository.cleanupExpiredProcessed() }
        }
    }

    suspend fun setAutoBookkeepingEnabled(enabled: Boolean) {
        autoBookkeepingEnabledCache.set(enabled)
        settings.setAutoBookkeepingEnabled(enabled)
        if (enabled) {
            paymentNotificationPresenter.ensureChannel()
        }
    }

    suspend fun dismissAutoBookkeepingHint() {
        settings.setAutoBookkeepingHintDismissed(true)
    }

    suspend fun setPaymentBannerDelaySeconds(seconds: Int) {
        settings.setPaymentBannerDelaySeconds(seconds)
    }

    /** 关闭时正在显示的胶囊立即改用通知。 */
    suspend fun setPaymentCapsuleEnabled(enabled: Boolean) {
        settings.setPaymentCapsuleEnabled(enabled)
        if (!enabled) withContext(Dispatchers.Main) { capsule.interrupt() }
    }

    suspend fun setNotificationSamplingEnabled(enabled: Boolean) {
        samplingEnabledCache.set(enabled)
        settings.setNotificationSamplingEnabled(enabled)
    }

    fun checkPermissionStatus(): SensingPermissionStatus {
        // 实时记账开着时先确保渠道存在，才能读到它的重要性（系统设置里的「悬浮通知」等被关闭会体现在这里）。
        if (autoBookkeepingEnabledCache.get() && SensingPermissions.hasPostNotificationsPermission(appContext)) {
            diagnostics.guard { paymentNotificationPresenter.ensureChannel() }
        }
        return SensingPermissions.check(appContext)
    }

    /** 监听服务当前是否真的连着系统（区别于设置里「通知使用权」开关是否打开）。 */
    fun isListenerConnected(): Boolean = diagnostics.snapshot.value.isConnected

    /**
     * 已授予通知使用权但监听服务没有连上时，请系统重新绑定一次（`requestRebind`）。
     * 返回是否发出了请求；未授权、已连接或系统拒绝时返回 false。
     */
    fun requestListenerRebindIfNeeded(force: Boolean = false): Boolean {
        if (!SensingPermissions.hasNotificationListenerAccess(appContext)) return false
        if (isListenerConnected()) return false
        // 页面反复回到前台时不要连续请求：自动触发至少间隔 10 秒，用户手动点「重新连接」不受限。
        val last = diagnostics.snapshot.value.lastRebindRequestedAt
        if (!force && last != null && System.currentTimeMillis() - last < MIN_AUTO_REBIND_INTERVAL_MS) return false
        val requested = diagnostics.guard { SensingPermissions.requestListenerRebind(appContext) } == true
        if (requested) diagnostics.onRebindRequested()
        return requested
    }

    /**
     * App 启动后调用：稍等一会儿让系统有机会自己绑定服务，仍然没连上再主动请求重新绑定。
     * 仅在实时记账或采样开着时才做，避免给没用到该功能的人多起一个后台服务。
     */
    fun scheduleStartupRebindCheck() {
        scope.launch {
            val wanted = autoBookkeepingEnabledCache.get() || samplingEnabledCache.get() ||
                settings.autoBookkeepingEnabled.first() || settings.notificationSamplingEnabled.first()
            if (!wanted) return@launch
            kotlinx.coroutines.delay(STARTUP_REBIND_DELAY_MS)
            requestListenerRebindIfNeeded()
        }
    }

    /**
     * 正式模式实时支付感应闭环：
     * `PaymentParser → PaymentEventMatcher → pending_payment → CategoryPredictor → PaymentNotificationPresenter`。
     *
     * 隐私红线：零原始通知文本落盘、零包含原始通知的 Log。
     */
    suspend fun processFormalSignal(signal: RawPaymentSignal): FormalSignalOutcome =
        signalMutex.withLock {
            if (!settings.autoBookkeepingEnabled.first()) {
                return@withLock FormalSignalOutcome.AutoBookkeepingDisabled
            }

            val parsed = when (val result = paymentParser.parse(signal)) {
                is PaymentParseResult.Parsed -> result.event
                is PaymentParseResult.Ignored -> return@withLock FormalSignalOutcome.ParseIgnored(result.reason)
            }

            val nowMs = System.currentTimeMillis()
            pruneInMemoryState(nowMs)

            // 同通知重复回调二次防重（覆盖合并后两条原始通知再次回调的场景）。
            val notifKey = parsed.notificationKey?.takeIf { it.isNotBlank() }
            if (notifKey != null) {
                val signature = SeenNotificationSignature(notifKey, parsed.postTime, parsed.dedupFingerprint)
                if (seenSignatures.containsKey(signature)) {
                    return@withLock FormalSignalOutcome.IgnoredSameNotification
                }
            }

            ledgerRepository.ensureDefaultLedger()

            val recentWindowStart = parsed.occurredAt - PaymentEventMatcher.DEFAULT_CROSS_SOURCE_MERGE_WINDOW_MS
            val recentRecords = pendingPaymentRepository.getRecentSince(recentWindowStart)
            val recentCandidates = recentRecords.map { record ->
                val meta = recentMetaByPaymentId[record.id]
                val cleaned = meta?.cleanedMerchant ?: record.rawMerchant?.let { MerchantNameNormalizer.clean(it) }
                val patternKey = meta?.patternKey ?: record.rawMerchant?.let { MerchantNameNormalizer.patternKey(it) }
                RecentPaymentCandidate(
                    id = record.id,
                    sourceCategory = meta?.sourceCategory ?: RecentPaymentCandidate.inferSourceCategory(record.channelKey),
                    channelKey = record.channelKey,
                    type = record.predictedType,
                    amount = record.amount,
                    currency = record.currency,
                    rawMerchant = record.rawMerchant,
                    cleanedMerchant = cleaned,
                    patternKey = patternKey,
                    cardLast4 = meta?.cardLast4 ?: extractCardLast4FromChannel(record.channelKey),
                    isRefund = record.isRefund,
                    occurredAt = record.occurredAt,
                    notificationKey = meta?.notificationKey,
                    postTime = meta?.postTime,
                    dedupFingerprint = record.dedupFingerprint,
                    sourceDisplayName = meta?.sourceDisplayName,
                    bankName = meta?.bankName,
                    flags = record.flags.mapNotNull { name ->
                        PaymentEventFlag.entries.firstOrNull { it.name == name }
                    }.toSet(),
                )
            }

            val decision = paymentEventMatcher.evaluate(parsed, recentCandidates)
            if (decision.action == PaymentMatchAction.IGNORE_SAME_NOTIFICATION) {
                return@withLock FormalSignalOutcome.IgnoredSameNotification
            }

            if (notifKey != null) {
                seenSignatures[SeenNotificationSignature(notifKey, parsed.postTime, parsed.dedupFingerprint)] = nowMs
            }

            if (decision.action == PaymentMatchAction.MERGE_CROSS_SOURCE) {
                val suggestion = decision.mergeSuggestion
                val existing = decision.matchedCandidateId?.let { pendingPaymentRepository.getById(it) }
                if (suggestion != null && existing != null && existing.status == PendingPaymentStatus.PENDING) {
                    val mergedEvent = parsed.copy(
                        channelKey = suggestion.preferredChannelKey,
                        rawMerchant = suggestion.mergedRawMerchant,
                        cleanedMerchant = suggestion.mergedCleanedMerchant,
                        patternKey = suggestion.mergedPatternKey,
                        cardLast4 = suggestion.mergedCardLast4,
                    )
                    val prediction = predictForEvent(mergedEvent, overrideLedgerId = existing.ledgerId)
                    val updated = existing.copy(
                        ledgerId = prediction.targetLedgerId,
                        channelKey = suggestion.preferredChannelKey,
                        rawMerchant = suggestion.mergedRawMerchant ?: existing.rawMerchant,
                        predictedAccountId = prediction.predictedAccountId ?: existing.predictedAccountId,
                        predictedTargetAccountId = prediction.predictedTargetAccountId
                            ?: existing.predictedTargetAccountId,
                        predictedCategoryId = prediction.resolvedCategoryId ?: existing.predictedCategoryId,
                        predictedMerchantId = prediction.predictedMerchantId ?: existing.predictedMerchantId,
                        confidenceLevel = prediction.confidenceLevel.name,
                        flags = existing.flags + decision.flags.map { it.name },
                        mergedSourceSummary = suggestion.summary,
                    )
                    // 预测期间可能刚好被记账或忽略：此时不写回，按下面的“疑似重复”另建一条。
                    val saved = pendingPaymentRepository.updateIfPending(updated).getOrNull()
                    if (saved != null) {
                        recentMetaByPaymentId[saved.id] = RecentSignalMeta(
                            sourceCategory = parsed.sourceCategory,
                            cardLast4 = suggestion.mergedCardLast4,
                            bankName = parsed.bankName,
                            sourceDisplayName = parsed.sourceDisplayName,
                            cleanedMerchant = suggestion.mergedCleanedMerchant,
                            patternKey = suggestion.mergedPatternKey,
                            notificationKey = parsed.notificationKey,
                            postTime = parsed.postTime,
                            recordedAt = nowMs,
                        )
                        scheduleBanner(saved.id)
                        return@withLock FormalSignalOutcome.CrossSourceMerged(saved.id)
                    }
                }
            }

            val prediction = predictForEvent(parsed)
            // 若原本判定为跨源合并但目标记录已确认/忽略无法再合并，则改为疑似重复警示并清空合并摘要，防止诱导二次记账。
            val (flagNames, mergedSummary) = resolveUnmergedFlagsAndSummary(decision)
            val draft = PendingPaymentDraft(
                ledgerId = prediction.targetLedgerId,
                channelKey = parsed.channelKey,
                rawMerchant = parsed.rawMerchant ?: parsed.cleanedMerchant,
                predictedType = parsed.type,
                amount = parsed.amount,
                currency = parsed.currency,
                predictedAccountId = prediction.predictedAccountId,
                predictedTargetAccountId = prediction.predictedTargetAccountId,
                predictedCategoryId = prediction.resolvedCategoryId,
                predictedMerchantId = prediction.predictedMerchantId,
                confidenceLevel = prediction.confidenceLevel.name,
                flags = flagNames,
                dedupFingerprint = parsed.dedupFingerprint,
                mergedSourceSummary = mergedSummary,
                occurredAt = parsed.occurredAt,
            )
            val created = pendingPaymentRepository.add(draft).getOrThrow()
            recentMetaByPaymentId[created.id] = RecentSignalMeta(
                sourceCategory = parsed.sourceCategory,
                cardLast4 = parsed.cardLast4,
                bankName = parsed.bankName,
                sourceDisplayName = parsed.sourceDisplayName,
                cleanedMerchant = parsed.cleanedMerchant,
                patternKey = parsed.patternKey,
                notificationKey = parsed.notificationKey,
                postTime = parsed.postTime,
                recordedAt = nowMs,
            )
            scheduleBanner(created.id)
            FormalSignalOutcome.Created(created.id, created.flags)
        }

    /**
     * 按设置的延迟（默认 4 秒）安排弹出待确认账单横幅；记录与待确认收件箱已经立即写好，这里只推迟横幅。
     */
    private suspend fun scheduleBanner(paymentId: String) {
        val delaySeconds = settings.paymentBannerDelaySeconds.first()
        bannerScheduler.schedule(paymentId, delaySeconds * 1000L)
    }

    /**
     * 等待结束后提醒：开了悬浮胶囊且现在能显示时交给胶囊，否则弹出通知横幅；同一笔只用其中一种。
     */
    private suspend fun postBannerIfStillPending(paymentId: String) {
        if (settings.paymentCapsuleEnabled.first() && offerToCapsule(paymentId)) return
        notifyIfStillPending(paymentId, silent = false)
    }

    /**
     * 复查：记录必须还在且仍是待确认（用户可能已在 App 内处理，或被合并 / 清理），
     * 才用最新数据（含合并后的分类）发出通知；发出后再复查一次，缩小与并发确认之间的空窗。
     */
    private suspend fun notifyIfStillPending(paymentId: String, silent: Boolean) {
        val validation = validatePending(paymentId) ?: return
        if (!showNotification(validation.payment, PaymentNotificationKind.of(validation), silent = silent)) return
        if (!isStillPending(paymentId)) paymentNotificationPresenter.cancel(paymentId)
    }

    private suspend fun validatePending(paymentId: String): PendingPaymentValidation? =
        pendingPaymentRepository.validateForReview(paymentId, settings.lastUsedAccountId.first())
            ?.takeIf { it.payment.status == PendingPaymentStatus.PENDING }

    private suspend fun isStillPending(paymentId: String): Boolean =
        pendingPaymentRepository.getById(paymentId)?.status == PendingPaymentStatus.PENDING

    /** @return 胶囊是否接手；false 时（没有权限、锁屏、横屏、窗口被拒绝、记录已处理）由通知负责。 */
    private suspend fun offerToCapsule(paymentId: String): Boolean {
        val validation = validatePending(paymentId) ?: return false
        val item = buildCapsuleItem(validation)
        val accepted = withContext(Dispatchers.Main) { capsule.offer(item) }
        if (!accepted) return false
        // 同一笔付款可能已有通知（例如之后又与银行短信合并）；胶囊接手后撤掉。
        paymentNotificationPresenter.cancel(paymentId)
        if (!isStillPending(paymentId)) withContext(Dispatchers.Main) { capsule.onHandled(paymentId) }
        return true
    }

    private suspend fun buildCapsuleItem(validation: PendingPaymentValidation): CapsuleItem {
        val payment = validation.payment
        val kind = PaymentNotificationKind.of(validation)
        val choices = if (payment.predictedType == TransactionType.TRANSFER) {
            emptyList()
        } else {
            val categories = categoryRepository.getByLedger(payment.ledgerId)
                .filter { !it.isArchived && it.type.name == payment.predictedType.name }
            val prediction = predictForEvent(payment.toEvent(), overrideLedgerId = payment.ledgerId)
            val candidates = QuickAddCategories.candidates(categories, prediction.candidateCategoryIds)
            // 付款时的预测排在最前，之后又记了别的账也不变。
            QuickAddCategories.firstRow(categories, candidates, emptyList(), payment.predictedCategoryId).map {
                CapsuleChoice(
                    it.category, it.label,
                    CategorySelection.label(categories, it.category.id) ?: it.category.name,
                )
            }
        }
        return CapsuleItem(
            paymentId = payment.id,
            kind = kind,
            type = payment.predictedType,
            amountText = Money.formatWithCurrency(payment.amount, payment.currency),
            sourceText = listOfNotNull(
                paymentNotificationPresenter.typeLabel(payment.predictedType),
                paymentNotificationPresenter.channelLabel(payment.channelKey),
                PaymentNotificationPresenter.merchantDisplay(payment),
            ).joinToString(" · "),
            reviewReason = paymentNotificationPresenter.reviewReason(payment),
            choices = choices,
            predictedCategoryId = payment.predictedCategoryId,
        )
    }

    private suspend fun recordFromCapsule(paymentId: String, categoryId: String?): CapsuleRecordResult {
        val result = diagnostics.guard { confirmPending(paymentId, categoryId) { _, _ -> } }
        return when (result) {
            is QuickConfirmResult.Confirmed -> CapsuleRecordResult.Recorded(result.transactionId)
            QuickConfirmResult.AlreadyHandled -> CapsuleRecordResult.AlreadyHandled
            QuickConfirmResult.RequiresManualReview, null -> CapsuleRecordResult.NeedsReview
        }
    }

    /**
     * 撤销刚从胶囊记下的账单：账单移入回收站、待确认记录恢复，两者在同一事务内，不会只成功一半。
     * 商家库与“渠道 → 账户”的记忆不回退，与在 App 里删除账单一致。
     */
    suspend fun undoConfirmation(paymentId: String, transactionId: String): Boolean = actionMutex.withLock {
        diagnostics.guard {
            database.withTransaction {
                transactionRepository.softDelete(transactionId).getOrThrow()
                pendingPaymentRepository.reopenAsPending(paymentId, from = PendingPaymentStatus.CONFIRMED).getOrThrow()
            }
            true
        } == true
    }

    private suspend fun showNotification(
        payment: PendingPayment,
        kind: PaymentNotificationKind,
        alertAgain: Boolean = true,
        silent: Boolean = false,
    ): Boolean {
        val categories = if (payment.predictedCategoryId == null) emptyList()
            else categoryRepository.getByLedger(payment.ledgerId)
        return paymentNotificationPresenter.show(
            payment = payment,
            kind = kind,
            category = categories.firstOrNull { it.id == payment.predictedCategoryId },
            categoryLabel = CategorySelection.label(categories, payment.predictedCategoryId),
            alertAgain = alertAgain,
            silent = silent,
            categoryColorSlots = if (categories.isEmpty()) emptyMap() else categoryRepository.colorSlots.first(),
        )
    }

    /**
     * 为指定支付事件预测账户与分类（证据充分时直接到二级），供实时感应与小窗切换账本复用。
     */
    suspend fun predictForEvent(
        event: ParsedPaymentEvent,
        overrideLedgerId: String? = null,
    ): CategoryPrediction {
        val ledgers = database.ledgerDao().getAll().map { it.toDomain() }
        val activeLedgers = ledgers.filter { !it.isArchived }
        val preferredLedgerId = overrideLedgerId
            ?: settings.currentLedgerId.first()
            ?: activeLedgers.firstOrNull()?.id
            ?: ledgers.firstOrNull()?.id.orEmpty()

        val preferredLedger = activeLedgers.firstOrNull { it.id == preferredLedgerId }
        val targetLedgerId = when {
            overrideLedgerId != null && preferredLedger != null -> preferredLedger.id
            preferredLedger != null && preferredLedger.baseCurrency == event.currency -> preferredLedger.id
            else -> activeLedgers.firstOrNull { it.baseCurrency == event.currency }?.id
                ?: preferredLedger?.id
                ?: activeLedgers.firstOrNull()?.id
                ?: preferredLedgerId
        }

        val categories = if (targetLedgerId.isNotEmpty()) {
            categoryRepository.getByLedger(targetLedgerId)
        } else {
            emptyList()
        }
        val merchants = if (targetLedgerId.isNotEmpty()) {
            merchantRepository.getByLedger(targetLedgerId)
        } else {
            emptyList()
        }
        val merchantIds = merchants.map { it.id }.toSet()
        val merchantAliases = if (targetLedgerId.isNotEmpty()) {
            pendingPaymentRepository.getMerchantAliases(targetLedgerId).map {
                MerchantAliasSnapshot(
                    ledgerId = it.ledgerId,
                    patternKey = it.patternKey,
                    merchantId = it.merchantId,
                    hitCount = it.hitCount,
                    lastUsedAt = it.lastUsedAt,
                )
            }
        } else {
            emptyList()
        }
        val merchantCategoryLinks = if (merchantIds.isNotEmpty()) {
            database.merchantCategoryDao().getAll()
                .asSequence()
                .filter { it.merchantId in merchantIds }
                .map { MerchantCategoryLinkSnapshot(it.merchantId, it.categoryId) }
                .toList()
        } else {
            emptyList()
        }
        val recentTransactions = if (targetLedgerId.isNotEmpty()) {
            database.transactionDao().observeRecent(targetLedgerId, RECENT_TX_PREDICTION_LIMIT)
                .first()
                .map { it.toDomain() }
        } else {
            emptyList()
        }
        val accounts = database.accountDao().getAll().map { it.toDomain() }
        val channelMappings = pendingPaymentRepository.getChannelAccountMappings().map {
            ChannelAccountMappingSnapshot(
                channelKey = it.channelKey,
                currency = it.currency,
                accountId = it.accountId,
                updatedAt = it.updatedAt,
            )
        }
        val lastUsedAccountId = settings.lastUsedAccountId.first()

        val input = PredictionInput(
            currentLedgerId = targetLedgerId,
            ledgers = ledgers,
            categories = categories,
            merchants = merchants,
            merchantAliases = merchantAliases,
            merchantCategoryLinks = merchantCategoryLinks,
            recentTransactions = recentTransactions,
            accounts = accounts,
            channelAccountMappings = channelMappings,
            lastUsedAccountId = lastUsedAccountId,
        )
        return categoryPredictor.predict(event, input)
    }

    /**
     * 通知快捷动作“记为 …”：
     * - 严格先通过 [PendingPaymentRepository.validateForReview] 校验 `canAutoConfirm`；
     * - 任何需人工确认场景（早于账户起始时间、缺必填分类/转入账户、`SUSPECTED_DUPLICATE`、`CROSS_SOURCE_MERGED`、
     *   `REFUND`、失效/归档关联）绝不擅改账户起始时间或丢单，一律保持 `PENDING` 并更新通知引导打开小窗；
     * - 严格走 [TransactionRepository.add] (`moveAccountStart = false`) 入库，回写记忆后立即撤掉通知。
     */
    suspend fun handleQuickConfirmAction(paymentId: String): QuickConfirmResult =
        confirmPending(paymentId, chosenCategoryId = null) { payment, kind ->
            showNotification(payment, kind, alertAgain = false)
        }

    /**
     * 通知按钮与悬浮胶囊共用的入账。
     *
     * @param chosenCategoryId 用户在胶囊里选中的分类；为 null 时用预测的分类。同样要通过有效性校验。
     * @param onNeedsReview 不能直接入账时如何告诉用户。
     */
    private suspend fun confirmPending(
        paymentId: String,
        chosenCategoryId: String?,
        onNeedsReview: suspend (PendingPayment, PaymentNotificationKind) -> Unit,
    ): QuickConfirmResult =
        actionMutex.withLock {
            val validation = pendingPaymentRepository.getById(paymentId)?.let {
                pendingPaymentRepository.validate(
                    it.copy(predictedCategoryId = chosenCategoryId ?: it.predictedCategoryId),
                    settings.lastUsedAccountId.first(),
                )
            }
            if (validation == null || validation.payment.status != PendingPaymentStatus.PENDING) {
                cancelBanner(paymentId)
                return@withLock QuickConfirmResult.AlreadyHandled
            }

            val payment = validation.payment
            if (!validation.canAutoConfirm) {
                onNeedsReview(payment, PaymentNotificationKind.of(validation))
                return@withLock QuickConfirmResult.RequiresManualReview
            }

            val accountId = payment.predictedAccountId
            if (accountId.isNullOrBlank()) {
                onNeedsReview(payment, PaymentNotificationKind.REVIEW)
                return@withLock QuickConfirmResult.RequiresManualReview
            }

            val isTransfer = payment.predictedType == TransactionType.TRANSFER
            // 后台快捷确认绝不静默提前账户初始时间（moveAccountStart 保持 false）。
            val result = recordLocked(
                paymentId,
                PendingRecord(
                    draft = TransactionDraft(
                        ledgerId = payment.ledgerId,
                        type = payment.predictedType,
                        amount = payment.amount,
                        currency = payment.currency,
                        accountId = accountId,
                        targetAccountId = payment.predictedTargetAccountId.takeIf { isTransfer },
                        categoryId = payment.predictedCategoryId.takeIf { !isTransfer },
                        merchantId = payment.predictedMerchantId.takeIf { !isTransfer },
                        transactionTime = payment.occurredAt,
                    ),
                    merchantText = payment.rawMerchant?.let {
                        MerchantNameNormalizer.clean(it) ?: it.trim().takeIf(String::isNotEmpty)
                    },
                ),
            )
            when (result) {
                is PendingRecordResult.Recorded -> QuickConfirmResult.Confirmed(result.transactionId)
                PendingRecordResult.AlreadyHandled -> QuickConfirmResult.AlreadyHandled
                is PendingRecordResult.Failed -> {
                    onNeedsReview(payment, PaymentNotificationKind.REVIEW)
                    QuickConfirmResult.RequiresManualReview
                }
            }
        }

    /**
     * 唯一的入账入口，胶囊、面板和通知都走这里：排队执行，并在同一个数据库事务里确认付款仍待确认、
     * 写入账单、标记已确认。任何一步失败都整体回滚，因此同一笔付款不会记两次，也不会只成功一半。
     */
    suspend fun recordPending(paymentId: String, record: PendingRecord): PendingRecordResult =
        actionMutex.withLock { recordLocked(paymentId, record) }

    private suspend fun recordLocked(paymentId: String, record: PendingRecord): PendingRecordResult {
        val recorded = try {
            try {
                writeRecord(paymentId, record, linkMerchant = true)
            } catch (_: MerchantLinkException) {
                // 商家建不了或归不了类不影响记账；事务已整体回滚，去掉这一步重来。
                writeRecord(paymentId, record, linkMerchant = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PendingRecordResult.Failed(e)
        }
        if (recorded == null) {
            cancelBanner(paymentId)
            return PendingRecordResult.AlreadyHandled
        }
        val (payment, transaction) = recorded
        diagnostics.guard {
            rememberChoices(payment, transaction, payment.rawMerchant ?: record.merchantText)
        }
        cancelBanner(paymentId)
        return PendingRecordResult.Recorded(transaction.id)
    }

    /** @return 付款已不是待确认时为 null。 */
    private suspend fun writeRecord(
        paymentId: String,
        record: PendingRecord,
        linkMerchant: Boolean,
    ): Pair<PendingPayment, Transaction>? = database.withTransaction {
        val payment = pendingPaymentRepository.getById(paymentId)
        if (payment?.status != PendingPaymentStatus.PENDING) return@withTransaction null
        val draft = record.draft
        val merchantId = if (linkMerchant && draft.type != TransactionType.TRANSFER) {
            resolveMerchant(draft, record.merchantText)
        } else {
            draft.merchantId
        }
        val saved = transactionRepository.add(draft.copy(merchantId = merchantId), record.moveAccountStart).getOrThrow()
        pendingPaymentRepository.markConfirmed(paymentId).getOrThrow()
        payment to saved
    }

    /**
     * 选中的商家归到这笔账单的一级分类；没有选中时按名称找到或新建商家。
     * 失败必须抛出：嵌套事务失败后外层已不能提交，由调用方整体重来。
     */
    private suspend fun resolveMerchant(draft: TransactionDraft, merchantText: String?): String? {
        val rootId = CategorySelection.merchantRootId(categoryRepository.getByLedger(draft.ledgerId), draft.categoryId)
        val selected = draft.merchantId?.takeIf { it.isNotBlank() }
        if (selected != null) {
            if (rootId != null) merchantRepository.assignToCategory(selected, rootId).getOrElse { throw MerchantLinkException(it) }
            return selected
        }
        val name = merchantText?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return merchantRepository.addMerchant(draft.ledgerId, name, setOfNotNull(rootId))
            .getOrElse { throw MerchantLinkException(it) }.id
    }

    /**
     * 忽略一笔待确认付款，并撤掉它的提醒。
     * @return 是否真的忽略了；已在别处记账或忽略时为 false，状态不变。
     */
    suspend fun handleDismissAction(paymentId: String): Boolean = actionMutex.withLock {
        val dismissed = pendingPaymentRepository.markDismissed(paymentId).isSuccess
        if (dismissed || !isStillPending(paymentId)) cancelBanner(paymentId)
        dismissed
    }

    /** 批量忽略待确认记录并撤掉全部对应通知。 */
    suspend fun dismissBatch(paymentIds: List<String>): Result<Int> = actionMutex.withLock {
        val result = pendingPaymentRepository.markDismissedBatch(paymentIds)
        if (result.isSuccess) {
            bannerScheduler.cancelAll(paymentIds)
            paymentNotificationPresenter.cancelAll(paymentIds)
            mainScope.launch { paymentIds.forEach(capsule::onHandled) }
        }
        result
    }

    /** 撤销忽略（恢复为 PENDING）；记录已不是“已忽略”时失败。 */
    suspend fun reopenPending(paymentId: String): Result<Unit> = actionMutex.withLock {
        pendingPaymentRepository.reopenAsPending(paymentId, from = PendingPaymentStatus.DISMISSED)
    }

    /** 清理超过 7 天的已确认 / 已忽略记录。 */
    suspend fun cleanupExpiredProcessed(): Int = pendingPaymentRepository.cleanupExpiredProcessed()

    /** 记账后记住账户与商家：最近账户、“渠道 → 账户”、“商家写法 → 商家”。 */
    private suspend fun rememberChoices(payment: PendingPayment, transaction: Transaction, merchantSample: String?) {
        settings.setLastUsedAccountId(transaction.accountId.ifEmpty { null })
        if (payment.channelKey.isNotBlank()) {
            pendingPaymentRepository.upsertChannelAccountMapping(
                channelKey = payment.channelKey,
                currency = transaction.currency,
                accountId = transaction.accountId,
            )
        }
        val merchantId = transaction.merchantId ?: return
        val patternKey = merchantSample?.let(MerchantNameNormalizer::patternKey)
        if (merchantSample != null && !patternKey.isNullOrBlank()) {
            pendingPaymentRepository.upsertMerchantAlias(
                ledgerId = transaction.ledgerId,
                patternKey = patternKey,
                rawSample = merchantSample,
                merchantId = merchantId,
            )
        }
    }

    /** 付款已处理：取消尚未弹出的提醒，并撤掉通知与胶囊。 */
    private fun cancelBanner(paymentId: String) {
        bannerScheduler.cancel(paymentId)
        paymentNotificationPresenter.cancel(paymentId)
        mainScope.launch { capsule.onHandled(paymentId) }
    }

    private fun pruneInMemoryState(nowMs: Long) {
        val cutoff = nowMs - IN_MEMORY_META_TTL_MS
        recentMetaByPaymentId.entries.removeIf { it.value.recordedAt < cutoff }
        seenSignatures.entries.removeIf { it.value < cutoff }
    }

    private fun extractCardLast4FromChannel(channelKey: String): String? {
        val trimmed = channelKey.trim()
        return if (trimmed.startsWith("bank_card_") && trimmed.length > "bank_card_".length) {
            trimmed.removePrefix("bank_card_")
        } else {
            null
        }
    }

    companion object {
        private const val STARTUP_REBIND_DELAY_MS = 3_000L
        private const val MIN_AUTO_REBIND_INTERVAL_MS = 10_000L
        private const val IN_MEMORY_META_TTL_MS = 10L * 60L * 1000L
        private const val RECENT_TX_PREDICTION_LIMIT = 1000

        /**
         * 当新建待确认记录（未合并到已有 `PENDING` 行）时计算最终 `flags` 与 `mergedSourceSummary`：
         * 若原判定为 `MERGE_CROSS_SOURCE` 但目标记录已确认/忽略，将 `CROSS_SOURCE_MERGED` 降级为
         * `SUSPECTED_DUPLICATE`（保留 `REFUND` 等其他标记）并清空 `mergedSourceSummary`，避免诱导二次记账。
         */
        internal fun resolveUnmergedFlagsAndSummary(
            decision: PaymentMatchDecision,
        ): Pair<Set<String>, String?> {
            if (decision.action == PaymentMatchAction.MERGE_CROSS_SOURCE) {
                val downgraded = (decision.flags - PaymentEventFlag.CROSS_SOURCE_MERGED +
                    PaymentEventFlag.SUSPECTED_DUPLICATE).map { it.name }.toSet()
                return downgraded to null
            }
            return decision.flags.map { it.name }.toSet() to decision.mergeSuggestion?.summary
        }
    }
}

/**
 * 实时记账已开启但无法正常工作的原因（用于在开关旁提示用户）。
 */
enum class SensingSetupIssue {
    LISTENER_ACCESS_MISSING,
    LISTENER_NOT_CONNECTED,
    POST_NOTIFICATIONS_MISSING,

    /** 「待确认账单」通知渠道被关闭（重要性为无）。 */
    PAYMENT_CHANNEL_BLOCKED,

    /** 渠道重要性低于「高」：不会以悬浮横幅弹出，只会静静躺在通知栏。 */
    PAYMENT_BANNER_DISABLED,
}

/**
 * 系统权限检测与引导跳转工具（兼容 API 26–36）。
 */
object SensingPermissions {

    /**
     * 根据权限状态与监听服务连接情况，列出让「实时记账」暂时无法工作的问题（空列表表示一切就绪）。
     */
    fun setupIssues(status: SensingPermissionStatus, listenerConnected: Boolean): List<SensingSetupIssue> = buildList {
        if (!status.hasNotificationListenerAccess) {
            add(SensingSetupIssue.LISTENER_ACCESS_MISSING)
        } else if (!listenerConnected) {
            add(SensingSetupIssue.LISTENER_NOT_CONNECTED)
        }
        if (!status.hasPostNotificationsPermission) {
            add(SensingSetupIssue.POST_NOTIFICATIONS_MISSING)
        } else {
            val importance = status.paymentChannelImportance
            if (importance != null) {
                if (importance == NotificationManager.IMPORTANCE_NONE) {
                    add(SensingSetupIssue.PAYMENT_CHANNEL_BLOCKED)
                } else if (importance < NotificationManager.IMPORTANCE_HIGH) {
                    add(SensingSetupIssue.PAYMENT_BANNER_DISABLED)
                }
            }
        }
    }

    /** 小米系（小米 / 红米 / POCO，MIUI 与 HyperOS）设备才需要额外的自启动引导。 */
    fun isXiaomiFamily(manufacturer: String?): Boolean =
        manufacturer?.trim()?.lowercase()?.let { it == "xiaomi" || it == "redmi" || it == "poco" } == true

    fun isXiaomiFamilyDevice(): Boolean = isXiaomiFamily(Build.MANUFACTURER)

    /**
     * 请系统重新绑定本应用的通知监听服务（需要已授予通知使用权）。
     */
    fun requestListenerRebind(context: Context): Boolean {
        NotificationListenerService.requestRebind(
            ComponentName(context, PaymentNotificationListenerService::class.java),
        )
        return true
    }

    /**
     * 跳转 MIUI / HyperOS「自启动管理」页；机型或系统版本不支持时回退到本应用的应用信息页。
     */
    fun openXiaomiAutostartSettings(context: Context): Boolean {
        val intent = Intent().setComponent(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    fun check(context: Context): SensingPermissionStatus = SensingPermissionStatus(
        hasNotificationListenerAccess = hasNotificationListenerAccess(context),
        hasPostNotificationsPermission = hasPostNotificationsPermission(context),
        canDrawOverlays = canDrawOverlays(context),
        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(context),
        requiresRestrictedSettingsGuide = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        paymentChannelImportance = paymentChannelImportance(context),
    )

    /** 读取「待确认账单」通知渠道的重要性；渠道不存在或读取失败返回 null。 */
    fun paymentChannelImportance(context: Context): Int? = runCatching {
        NotificationManagerCompat.from(context)
            .getNotificationChannel(PaymentNotificationPresenter.CHANNEL_ID)?.importance
    }.getOrNull()

    /**
     * 跳转到「待确认账单」通知渠道的系统设置页（HyperOS 默认关闭「悬浮通知」，需要在这里打开）；
     * 不支持时回退到本应用的通知设置页。
     */
    fun openPaymentChannelSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, PaymentNotificationPresenter.CHANNEL_ID)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppNotificationSettings(context)
    }

    fun hasNotificationListenerAccess(context: Context): Boolean = runCatching {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }.getOrDefault(false)

    fun hasPostNotificationsPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            runCatching {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }.getOrDefault(true)
        }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    /**
     * 一键跳转本应用「应用信息」页，供 Android 13+ 侧载用户在右上角菜单（⋮）开启「允许受限制的设置」。
     */
    fun openAppDetailsSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent)
    }

    /**
     * 跳转系统「通知使用权」列表页。
     */
    fun openNotificationListenerSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    /**
     * 跳转系统「应用通知设置」页（当 Android 13+ 拒绝弹窗授权或低版本关闭通知时兜底）。
     */
    fun openAppNotificationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    /**
     * 跳转系统电池优化设置页（不申请敏感的 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限）。
     */
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    fun canDrawOverlays(context: Context): Boolean =
        runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    /** 跳转“显示悬浮窗”授权页；部分系统只能打开应用列表，由用户自己找到本应用。 */
    fun openOverlayPermissionSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        return launchSafely(
            context,
            Intent(intent).setData(Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) || launchSafely(context, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) || openAppDetailsSettings(context)
    }

    /** 跳转 MIUI / HyperOS 的应用权限页（含“后台弹出界面”）；不支持时回退到应用信息页。 */
    fun openXiaomiPermissionEditor(context: Context): Boolean {
        val intent = Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent) || openAppDetailsSettings(context)
    }

    private fun launchSafely(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
