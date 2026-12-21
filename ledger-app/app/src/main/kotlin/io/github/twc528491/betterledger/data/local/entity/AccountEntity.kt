package io.github.twc528491.betterledger.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import io.github.twc528491.betterledger.domain.model.AccountType

/**
 * 账户（v5 起为全局实体，所有账本共享）。
 * 某账本可使用的账户为 `currency == Ledger.baseCurrency` 的账户；余额汇总全部账本中的交易。
 */
@Entity(tableName = "account")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: AccountType,
    val currency: String,
    val initialBalance: Long,
    val initialBalanceTime: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val isArchived: Boolean,
    /** 生息账户（v7）：余额会因利息自行增长，校准出的正差额默认记为利息。 */
    @ColumnInfo(defaultValue = "0")
    val isInterestBearing: Boolean = false,
    /** 年化利率，单位为万分之一（1.85% = 185）；仅用于估算显示，null 表示未填写。 */
    val annualRateBps: Int? = null,
)
