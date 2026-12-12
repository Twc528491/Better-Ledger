package io.github.twc528491.betterledger.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.twc528491.betterledger.domain.model.TransactionType

/**
 * 待确认支付队列（v6 新增，临时收件箱表）。
 *
 * 刻意不建数据库外键，仅存逻辑 ID，避免扩大 PurgeRepository / AccountMergeRepository 的侵入面；
 * 打开小窗或确认入库前由 PendingPaymentRepository 实时校验账本/账户/分类/商家是否仍有效。
 * 已确认（CONFIRMED）或已忽略（DISMISSED）记录超过 7 天自动清理，且不纳入长期 JSON 备份。
 */
@Entity(
    tableName = "pending_payment",
    indices = [
        Index(value = ["status", "occurredAt"]),
        Index(value = ["ledgerId", "status"]),
        Index("dedupFingerprint"),
    ],
)
data class PendingPaymentEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val channelKey: String,
    val rawMerchant: String?,
    val predictedType: TransactionType,
    /** 最小货币单位正整数（例如 ¥25.36 -> 2536L）。 */
    val amount: Long,
    val currency: String,
    val predictedAccountId: String?,
    val predictedTargetAccountId: String?,
    val predictedCategoryId: String?,
    val predictedMerchantId: String?,
    val confidenceLevel: String,
    /** 逗号分隔标记（如 `SUSPECTED_DUPLICATE,REFUND`），无标记为空串。 */
    val flags: String,
    val dedupFingerprint: String,
    val mergedSourceSummary: String?,
    /** `PENDING` / `CONFIRMED` / `DISMISSED`。 */
    val status: String,
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
)
