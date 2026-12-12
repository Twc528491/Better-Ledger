package io.github.twc528491.betterledger.domain.model

/** 待确认支付状态。 */
enum class PendingPaymentStatus {
    PENDING,
    CONFIRMED,
    DISMISSED,
}

/** 待确认支付标记常量与编解码工具。 */
object PendingPaymentFlags {
    const val SUSPECTED_DUPLICATE = "SUSPECTED_DUPLICATE"
    const val CROSS_SOURCE_MERGED = "CROSS_SOURCE_MERGED"
    const val REFUND = "REFUND"

    fun parse(raw: String): Set<String> =
        raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    fun encode(flags: Collection<String>): String =
        flags.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .joinToString(",")
}

/** 商家别名映射（领域模型）。 */
data class MerchantAlias(
    val id: String,
    val ledgerId: String,
    val patternKey: String,
    val rawSample: String,
    val merchantId: String,
    val hitCount: Int,
    val lastUsedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

/** 支付渠道到全局账户的映射（领域模型）。 */
data class ChannelAccountMapping(
    val channelKey: String,
    val currency: String,
    val accountId: String,
    val updatedAt: Long,
)

/** 待确认支付记录（领域模型）。amount 为最小货币单位正整数。 */
data class PendingPayment(
    val id: String,
    val ledgerId: String,
    val channelKey: String,
    val rawMerchant: String?,
    val predictedType: TransactionType,
    val amount: Long,
    val currency: String,
    val predictedAccountId: String?,
    val predictedTargetAccountId: String?,
    val predictedCategoryId: String?,
    val predictedMerchantId: String?,
    val confidenceLevel: String,
    val flags: Set<String>,
    val dedupFingerprint: String,
    val mergedSourceSummary: String?,
    val status: PendingPaymentStatus,
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val isSuspectedDuplicate: Boolean get() = PendingPaymentFlags.SUSPECTED_DUPLICATE in flags
    val isCrossSourceMerged: Boolean get() = PendingPaymentFlags.CROSS_SOURCE_MERGED in flags
    val isRefund: Boolean get() = PendingPaymentFlags.REFUND in flags
}
