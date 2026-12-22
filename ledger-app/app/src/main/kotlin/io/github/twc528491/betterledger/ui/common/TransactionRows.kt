package io.github.twc528491.betterledger.ui.common

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Merchant
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import java.time.LocalDate
import java.util.Locale

/** 显示账单所需的名称与图标，按 ID 查找。 */
@Immutable
data class TransactionNames(
    val categories: Map<String, Category> = emptyMap(),
    val merchants: Map<String, String> = emptyMap(),
    val accounts: Map<String, String> = emptyMap(),
    val tags: Map<String, List<String>> = emptyMap(),
) {
    companion object {
        fun of(
            categories: List<Category>,
            merchants: List<Merchant>,
            accounts: List<Account>,
            tags: Map<String, List<String>> = emptyMap(),
        ) = TransactionNames(
            categories = categories.associateBy { it.id },
            merchants = merchants.associate { it.id to it.name },
            accounts = accounts.associate { it.id to it.name },
            tags = tags,
        )
    }

    /** 标题：商家 → 备注 → 分类名；转账没有备注时为 [transferLabel]。 */
    fun title(tx: Transaction, transferLabel: String): String =
        tx.merchantId?.let { merchants[it] }
            ?: tx.note?.takeIf { it.isNotEmpty() }
            ?: categories[tx.categoryId]?.name
            ?: transferLabel

    /** 副标题：转账为“转出 → 转入”；其余为分类与账户。标题已经是分类名时改写其一级分类，不重复。 */
    fun subtitle(tx: Transaction): String {
        val account = accounts[tx.accountId].orEmpty()
        val main = if (tx.type == TransactionType.TRANSFER) {
            "$account → ${accounts[tx.targetAccountId].orEmpty()}"
        } else {
            val category = categories[tx.categoryId]
            val titled = tx.merchantId?.let { merchants[it] } != null || !tx.note.isNullOrEmpty()
            val shown = if (titled) category?.name else category?.parentId?.let { categories[it]?.name }
            listOfNotNull(shown, account.takeIf { it.isNotEmpty() }).joinToString(" · ")
        }
        val tagged = tags[tx.id].orEmpty()
        return if (tagged.isEmpty()) main else "$main · ${tagged.joinToString("|")}"
    }
}

/** 日期分组标题：“今天”“昨天”“12月20日 周日”；不是今年的日期带年份。 */
fun dayLabel(date: LocalDate, today: LocalDate, locale: Locale, todayLabel: String, yesterdayLabel: String): String =
    when (date) {
        today -> todayLabel
        today.minusDays(1) -> yesterdayLabel
        else -> "${DateLabels.shortDate(date, today, locale)} ${DateLabels.weekday(date.dayOfWeek, locale)}"
    }

@Composable
fun dayLabel(date: LocalDate, today: LocalDate): String = dayLabel(
    date, today, androidx.compose.ui.platform.LocalConfiguration.current.locales[0],
    stringResource(R.string.label_today), stringResource(R.string.label_yesterday),
)

/** 每天的合计：只计支出；当天没有支出时不显示。 */
@Composable
fun DayExpenseText(expense: Long) {
    if (expense <= 0L) return
    val spoken = stringResource(R.string.tx_day_expense, amountText(expense))
    Text(
        amountText(-expense),
        style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium).copy(fontSize = 13.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.semantics { contentDescription = spoken },
    )
}

/** 转账明细的金额：双向箭头 + 蓝色数字；其余类型见 [transactionAmountText]。 */
@Composable
fun TransactionAmount(
    type: TransactionType,
    amount: Long,
    modifier: Modifier = Modifier,
    /** 需要表明方向时（账户详情里的转账）自带符号的金额；缺省按类型决定。 */
    text: String = transactionAmountText(type, amount),
) {
    val color = amountColor(type)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (type == TransactionType.TRANSFER) {
            Icon(LedgerIcons.TransferBold, null, Modifier.padding(end = 5.dp).size(14.dp), tint = color)
        }
        Text(
            text,
            style = LedgerNumerals.of(MaterialTheme.typography.bodyLarge),
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 交易列表行，首页、账单与统计的每日共用。[selected] 为 null 时不在多选状态。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionRow(
    tx: Transaction,
    names: TransactionNames,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    selected: Boolean? = null,
) {
    val background by animateColorAsState(
        if (selected == true) selectionHighlightColor() else Color.Transparent, tween(150), label = "tx-selected-bg",
    )
    val transferLabel = stringResource(R.string.type_transfer)
    val title = remember(tx, names, transferLabel) { names.title(tx, transferLabel) }
    val subtitle = remember(tx, names) { names.subtitle(tx) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
            .combinedClickable(
                onClick = onClick,
                onClickLabel = stringResource(
                    when (selected) {
                        null -> R.string.tx_edit
                        true -> R.string.tx_deselect
                        false -> R.string.tx_select
                    },
                ),
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
                hapticFeedbackEnabled = false,
            )
            .then(if (selected != null) Modifier.semantics { this.selected = selected } else Modifier)
            .heightIn(min = 58.dp)
            .padding(horizontal = PageMargin, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Crossfade(selected == true, animationSpec = tween(150), label = "tx-badge") { checked ->
                if (checked) SelectionCheckCircle(selected = true, sizeDp = 36) else TransactionBadge(tx, names, transferLabel)
            }
            if (selected == false) {
                SelectionCheckCircle(selected = false, sizeDp = 14, modifier = Modifier.align(Alignment.BottomEnd))
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TransactionAmount(tx.type, tx.amount)
    }
}

@Composable
private fun TransactionBadge(tx: Transaction, names: TransactionNames, transferLabel: String) {
    if (tx.type == TransactionType.TRANSFER) {
        TonalIconBadge(LedgerIcons.Transfer, transferContainerColor(), transferColor(), transferLabel)
        return
    }
    val category = names.categories[tx.categoryId]
    val name = category?.name ?: stringResource(R.string.label_other)
    CategoryBadge(
        name = name,
        type = if (tx.type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE,
        visualKey = tx.categoryId ?: name,
        iconKey = category?.iconKey,
    )
}
