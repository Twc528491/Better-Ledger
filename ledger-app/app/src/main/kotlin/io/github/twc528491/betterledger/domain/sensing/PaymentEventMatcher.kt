package io.github.twc528491.betterledger.domain.sensing

import io.github.twc528491.betterledger.domain.model.TransactionType
import java.util.Locale
import kotlin.math.abs

/**
 * 待确认支付事件标记（与 `pending_payment.flags` 字段对齐）。
 */
enum class PaymentEventFlag {
    SUSPECTED_DUPLICATE,
    CROSS_SOURCE_MERGED,
    REFUND,
    ;

    companion object {
        fun encode(flags: Set<PaymentEventFlag>): String =
            flags.sortedBy { it.ordinal }.joinToString(",") { it.name }

        fun decode(raw: String?): Set<PaymentEventFlag> {
            if (raw.isNullOrBlank()) return emptySet()
            return raw.split(',')
                .mapNotNull { token ->
                    val name = token.trim()
                    entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                }
                .toSet()
        }
    }
}

/**
 * 支付事件匹配处理动作。
 */
enum class PaymentMatchAction {
    /** 同一条通知的重复回调（相同 notificationKey + postTime + dedupFingerprint）：静默防重忽略。 */
    IGNORE_SAME_NOTIFICATION,

    /** 全新独立交易：正常创建待确认记录。 */
    CREATE_NEW,

    /** 短时间窗内来自不同通知的同额同商户（或同额同渠道无商户）：绝不吞单，标注 SUSPECTED_DUPLICATE 交由用户确认。 */
    CREATE_SUSPECTED_DUPLICATE,

    /** 短时间窗内第三方支付与银行短信/银行 App 同额同方向到达：建议跨源合并并补全商户/卡尾号线索。 */
    MERGE_CROSS_SOURCE,
}

/**
 * 近期候选事件摘要（纯 Kotlin 只读快照，零 Room / Android 依赖）。
 */
data class RecentPaymentCandidate(
    val id: String,
    val sourceCategory: NotificationSourceCategory,
    val channelKey: String,
    val type: TransactionType,
    val amount: Long,
    val currency: String,
    val rawMerchant: String? = null,
    val cleanedMerchant: String? = null,
    val patternKey: String? = null,
    val cardLast4: String? = null,
    val isRefund: Boolean = false,
    val occurredAt: Long,
    val notificationKey: String? = null,
    val postTime: Long? = null,
    val dedupFingerprint: String,
    val sourceDisplayName: String? = null,
    val bankName: String? = null,
    val flags: Set<PaymentEventFlag> = emptySet(),
) {
    companion object {
        /**
         * 当上游仅持有持久化后的 `channelKey`（如 `pending_payment` 行）时，推导来源大类。
         */
        fun inferSourceCategory(channelKey: String): NotificationSourceCategory {
            val key = channelKey.trim().lowercase(Locale.ROOT)
            return when {
                key.startsWith("wechat") -> NotificationSourceCategory.WECHAT
                key.startsWith("alipay") -> NotificationSourceCategory.ALIPAY
                key.startsWith("unionpay") -> NotificationSourceCategory.UNIONPAY
                key == ParsedPaymentEvent.CHANNEL_BANK_SMS -> NotificationSourceCategory.SMS
                else -> NotificationSourceCategory.BANK
            }
        }

        fun fromEvent(
            id: String,
            event: ParsedPaymentEvent,
            flags: Set<PaymentEventFlag> = emptySet(),
        ): RecentPaymentCandidate = RecentPaymentCandidate(
            id = id,
            sourceCategory = event.sourceCategory,
            channelKey = event.channelKey,
            type = event.type,
            amount = event.amount,
            currency = event.currency,
            rawMerchant = event.rawMerchant,
            cleanedMerchant = event.cleanedMerchant,
            patternKey = event.patternKey,
            cardLast4 = event.cardLast4,
            isRefund = event.isRefund,
            occurredAt = event.occurredAt,
            notificationKey = event.notificationKey,
            postTime = event.postTime,
            dedupFingerprint = event.dedupFingerprint,
            sourceDisplayName = event.sourceDisplayName,
            bankName = event.bankName,
            flags = flags,
        )
    }
}

/**
 * 跨源合并建议：合并第三方支付（商户名）与银行短信/银行 App（卡尾号）的互补线索。
 */
data class CrossSourceMergeSuggestion(
    val matchedCandidateId: String,
    val mergedRawMerchant: String?,
    val mergedCleanedMerchant: String?,
    val mergedPatternKey: String?,
    val mergedCardLast4: String?,
    val preferredChannelKey: String,
    val summary: String,
)

/**
 * 事件匹配判定结果。
 */
data class PaymentMatchDecision(
    val action: PaymentMatchAction,
    val flags: Set<PaymentEventFlag> = emptySet(),
    val matchedCandidateId: String? = null,
    val mergeSuggestion: CrossSourceMergeSuggestion? = null,
)

/**
 * 纯 Kotlin 支付事件去重、疑似重复检测与跨源合并匹配器。
 *
 * 严格遵循产品决策（HANDOFF 2.8）：
 * 1. 仅当同一条通知重复回调（相同 `notificationKey` + `postTime` + `dedupFingerprint`）时返回 [PaymentMatchAction.IGNORE_SAME_NOTIFICATION]；
 * 2. 短时间窗（默认 120 秒）内来自不同通知的同额同商户（或同额同渠道无商户）**绝不丢弃**，返回 [PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE]；
 * 3. 短时间窗（默认 180 秒）内第三方支付（微信/支付宝/云闪付）与银行短信/银行 App 同额同方向到达时，返回 [PaymentMatchAction.MERGE_CROSS_SOURCE]；
 * 4. 所有退款事件保留 [PaymentEventFlag.REFUND] 标记。
 */
class PaymentEventMatcher(
    private val suspectedDuplicateWindowMs: Long = DEFAULT_SUSPECTED_DUPLICATE_WINDOW_MS,
    private val crossSourceMergeWindowMs: Long = DEFAULT_CROSS_SOURCE_MERGE_WINDOW_MS,
) {

    init {
        require(suspectedDuplicateWindowMs >= 0L) { "suspectedDuplicateWindowMs must be >= 0" }
        require(crossSourceMergeWindowMs >= 0L) { "crossSourceMergeWindowMs must be >= 0" }
    }

    fun evaluate(
        event: ParsedPaymentEvent,
        recentCandidates: List<RecentPaymentCandidate>,
    ): PaymentMatchDecision {
        // 1. 同通知静默防重：必须三要素全部一致（notificationKey 非空且相同 + postTime 相同 + dedupFingerprint 相同）
        if (!event.notificationKey.isNullOrBlank()) {
            val exactSameNotification = recentCandidates.firstOrNull { candidate ->
                candidate.notificationKey == event.notificationKey &&
                    candidate.postTime != null &&
                    candidate.postTime == event.postTime &&
                    candidate.dedupFingerprint == event.dedupFingerprint
            }
            if (exactSameNotification != null) {
                return PaymentMatchDecision(
                    action = PaymentMatchAction.IGNORE_SAME_NOTIFICATION,
                    flags = emptySet(),
                    matchedCandidateId = exactSameNotification.id,
                )
            }
        }

        val baseFlags = if (event.isRefund) setOf(PaymentEventFlag.REFUND) else emptySet()

        // 2. 跨源合并建议：第三方支付（微信/支付宝/云闪付） <-> 银行短信/银行 App，短时同额同方向到达
        val crossSourceMatch = recentCandidates
            .asSequence()
            .filter { candidate -> isCrossSourceMergeCandidate(event, candidate) }
            .minByOrNull { candidate -> abs(event.occurredAt - candidate.occurredAt) }

        if (crossSourceMatch != null) {
            val suggestion = buildCrossSourceMergeSuggestion(event, crossSourceMatch)
            return PaymentMatchDecision(
                action = PaymentMatchAction.MERGE_CROSS_SOURCE,
                flags = baseFlags + PaymentEventFlag.CROSS_SOURCE_MERGED,
                matchedCandidateId = crossSourceMatch.id,
                mergeSuggestion = suggestion,
            )
        }

        // 3. 短时疑似重复（不同通知，同额同商户或同额同渠道无商户）：绝不吞单，标注 SUSPECTED_DUPLICATE
        val duplicateMatch = recentCandidates
            .asSequence()
            .filter { candidate -> isSuspectedDuplicateCandidate(event, candidate) }
            .minByOrNull { candidate -> abs(event.occurredAt - candidate.occurredAt) }

        if (duplicateMatch != null) {
            return PaymentMatchDecision(
                action = PaymentMatchAction.CREATE_SUSPECTED_DUPLICATE,
                flags = baseFlags + PaymentEventFlag.SUSPECTED_DUPLICATE,
                matchedCandidateId = duplicateMatch.id,
            )
        }

        // 4. 全新独立事件
        return PaymentMatchDecision(
            action = PaymentMatchAction.CREATE_NEW,
            flags = baseFlags,
        )
    }

    private fun isCrossSourceMergeCandidate(
        event: ParsedPaymentEvent,
        candidate: RecentPaymentCandidate,
    ): Boolean {
        // 已完成跨源合并的记录不再参与二次跨源合并，防止短时连买第二笔同价交易被错误吞并
        if (PaymentEventFlag.CROSS_SOURCE_MERGED in candidate.flags) return false
        if (abs(event.occurredAt - candidate.occurredAt) > crossSourceMergeWindowMs) return false
        if (event.amount != candidate.amount) return false
        if (!event.currency.equals(candidate.currency, ignoreCase = true)) return false
        if (event.type != candidate.type) return false
        if (event.isRefund != candidate.isRefund) return false

        val isCrossPair =
            (isThirdPartyPay(event.sourceCategory) && isBankChannel(candidate.sourceCategory)) ||
                (isBankChannel(event.sourceCategory) && isThirdPartyPay(candidate.sourceCategory))
        if (!isCrossPair) return false

        // 若两侧都带卡尾号，必须一致
        val eventCard = event.cardLast4?.takeIf { it.isNotBlank() }
        val candidateCard = candidate.cardLast4?.takeIf { it.isNotBlank() }
        if (eventCard != null && candidateCard != null && eventCard != candidateCard) {
            return false
        }

        // 若两侧都带有效商户，必须相容（一致或包含关系）；若一侧无商户则天然互补
        val eventKey = resolvedPatternKey(event.patternKey, event.cleanedMerchant, event.rawMerchant)
        val candidateKey = resolvedPatternKey(candidate.patternKey, candidate.cleanedMerchant, candidate.rawMerchant)
        if (eventKey != null && candidateKey != null && !merchantsCompatible(eventKey, candidateKey)) {
            return false
        }

        return true
    }

    private fun isSuspectedDuplicateCandidate(
        event: ParsedPaymentEvent,
        candidate: RecentPaymentCandidate,
    ): Boolean {
        if (abs(event.occurredAt - candidate.occurredAt) > suspectedDuplicateWindowMs) return false
        if (event.amount != candidate.amount) return false
        if (!event.currency.equals(candidate.currency, ignoreCase = true)) return false
        if (event.type != candidate.type) return false
        if (event.isRefund != candidate.isRefund) return false

        val eventKey = resolvedPatternKey(event.patternKey, event.cleanedMerchant, event.rawMerchant)
        val candidateKey = resolvedPatternKey(candidate.patternKey, candidate.cleanedMerchant, candidate.rawMerchant)

        return when {
            eventKey != null && candidateKey != null -> eventKey == candidateKey
            eventKey == null && candidateKey == null ->
                event.channelKey.equals(candidate.channelKey, ignoreCase = true)
            else -> false
        }
    }

    private fun buildCrossSourceMergeSuggestion(
        event: ParsedPaymentEvent,
        candidate: RecentPaymentCandidate,
    ): CrossSourceMergeSuggestion {
        val eventIsThirdParty = isThirdPartyPay(event.sourceCategory)
        val thirdPartyMerchant = if (eventIsThirdParty) {
            Triple(event.rawMerchant, event.cleanedMerchant, event.patternKey)
        } else {
            Triple(candidate.rawMerchant, candidate.cleanedMerchant, candidate.patternKey)
        }
        val bankMerchant = if (eventIsThirdParty) {
            Triple(candidate.rawMerchant, candidate.cleanedMerchant, candidate.patternKey)
        } else {
            Triple(event.rawMerchant, event.cleanedMerchant, event.patternKey)
        }

        val mergedRawMerchant = thirdPartyMerchant.first?.takeIf { it.isNotBlank() }
            ?: bankMerchant.first?.takeIf { it.isNotBlank() }
        val mergedCleanedMerchant = thirdPartyMerchant.second?.takeIf { it.isNotBlank() }
            ?: bankMerchant.second?.takeIf { it.isNotBlank() }
            ?: mergedRawMerchant?.let { MerchantNameNormalizer.clean(it) }
        val mergedPatternKey = thirdPartyMerchant.third?.takeIf { it.isNotBlank() }
            ?: bankMerchant.third?.takeIf { it.isNotBlank() }
            ?: mergedCleanedMerchant?.let { MerchantNameNormalizer.patternKey(it) }

        val mergedCardLast4 = if (eventIsThirdParty) {
            candidate.cardLast4?.takeIf { it.isNotBlank() } ?: event.cardLast4?.takeIf { it.isNotBlank() }
        } else {
            event.cardLast4?.takeIf { it.isNotBlank() } ?: candidate.cardLast4?.takeIf { it.isNotBlank() }
        }

        val thirdPartyChannel = if (eventIsThirdParty) event.channelKey else candidate.channelKey
        val preferredChannelKey = mergedCardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) }
            ?: thirdPartyChannel

        val thirdPartyLabel = if (eventIsThirdParty) {
            sourceLabel(event.sourceCategory, event.sourceDisplayName, event.bankName)
        } else {
            sourceLabel(candidate.sourceCategory, candidate.sourceDisplayName, candidate.bankName)
        }
        val bankLabelBase = if (eventIsThirdParty) {
            sourceLabel(candidate.sourceCategory, candidate.sourceDisplayName, candidate.bankName)
        } else {
            sourceLabel(event.sourceCategory, event.sourceDisplayName, event.bankName)
        }
        val bankLabel = if (mergedCardLast4 != null) "$bankLabelBase(尾号$mergedCardLast4)" else bankLabelBase

        val summary = buildString {
            append(thirdPartyLabel)
            append(" + ")
            append(bankLabel)
            if (!mergedCleanedMerchant.isNullOrBlank()) {
                append(" · ")
                append(mergedCleanedMerchant)
            }
        }

        return CrossSourceMergeSuggestion(
            matchedCandidateId = candidate.id,
            mergedRawMerchant = mergedRawMerchant,
            mergedCleanedMerchant = mergedCleanedMerchant,
            mergedPatternKey = mergedPatternKey,
            mergedCardLast4 = mergedCardLast4,
            preferredChannelKey = preferredChannelKey,
            summary = summary,
        )
    }

    private fun resolvedPatternKey(
        patternKey: String?,
        cleanedMerchant: String?,
        rawMerchant: String?,
    ): String? =
        patternKey?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            ?: cleanedMerchant?.let { MerchantNameNormalizer.patternKey(it) }
            ?: rawMerchant?.let { MerchantNameNormalizer.patternKey(it) }

    private fun merchantsCompatible(a: String, b: String): Boolean =
        a == b || (a.length >= 2 && b.contains(a)) || (b.length >= 2 && a.contains(b))

    private fun isThirdPartyPay(category: NotificationSourceCategory): Boolean =
        category == NotificationSourceCategory.WECHAT ||
            category == NotificationSourceCategory.ALIPAY ||
            category == NotificationSourceCategory.UNIONPAY

    private fun isBankChannel(category: NotificationSourceCategory): Boolean =
        category == NotificationSourceCategory.BANK ||
            category == NotificationSourceCategory.SMS

    private fun sourceLabel(
        category: NotificationSourceCategory,
        displayName: String?,
        bankName: String?,
    ): String {
        if (!bankName.isNullOrBlank() && isBankChannel(category)) return bankName
        if (!displayName.isNullOrBlank()) return displayName
        return when (category) {
            NotificationSourceCategory.WECHAT -> "微信支付"
            NotificationSourceCategory.ALIPAY -> "支付宝"
            NotificationSourceCategory.UNIONPAY -> "云闪付"
            NotificationSourceCategory.BANK -> "银行通知"
            NotificationSourceCategory.SMS -> "银行短信"
        }
    }

    companion object {
        const val DEFAULT_SUSPECTED_DUPLICATE_WINDOW_MS: Long = 120_000L
        const val DEFAULT_CROSS_SOURCE_MERGE_WINDOW_MS: Long = 180_000L
    }
}
