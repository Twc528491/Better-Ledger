package io.github.twc528491.betterledger.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 商家别名映射（v6 新增，持久化规则表，按账本隔离）。
 * 将通知中含门店/编号/平台前缀的原始商户名规范化为 [patternKey] 后映射到现有 [MerchantEntity]，
 * 以现有 Merchant + merchant_category 作为单一事实源，不另建平行记忆表。
 */
@Entity(
    tableName = "merchant_alias",
    foreignKeys = [
        ForeignKey(
            entity = LedgerEntity::class,
            parentColumns = ["id"],
            childColumns = ["ledgerId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = MerchantEntity::class,
            parentColumns = ["id"],
            childColumns = ["merchantId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["ledgerId", "patternKey"], unique = true),
        Index("merchantId"),
    ],
)
data class MerchantAliasEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val patternKey: String,
    val rawSample: String,
    val merchantId: String,
    val hitCount: Int,
    val lastUsedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
)
