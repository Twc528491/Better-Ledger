package io.github.twc528491.betterledger.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * 支付渠道 / 卡尾号到全局账户的默认映射（v6 新增，全局跨账本共享）。
 * 按 `(channelKey, currency)` 定位默认 [AccountEntity]。
 */
@Entity(
    tableName = "channel_account_mapping",
    primaryKeys = ["channelKey", "currency"],
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("accountId"),
    ],
)
data class ChannelAccountMappingEntity(
    val channelKey: String,
    val currency: String,
    val accountId: String,
    val updatedAt: Long,
)
