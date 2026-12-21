package io.github.twc528491.betterledger.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 余额校准点（v7）：在 [time] 时刻，账户余额就是 [balance]。
 *
 * 保存的是事实，不是差额：差额由账单实时算出，事后补记 [time] 之前的账单不会再次改动余额。
 * 账户是全局实体而账单必须属于某个账本，因此校准点不放进 `transaction` 表。
 */
@Entity(
    tableName = "balance_checkpoint",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["accountId", "time"])],
)
data class BalanceCheckpointEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    /** 实际余额（最小货币单位，可为负）。 */
    val balance: Long,
    val time: Long,
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
)
