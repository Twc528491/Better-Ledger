package io.github.twc528491.betterledger.ui.quickadd

import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.prediction.PredictionReason
import io.github.twc528491.betterledger.ui.transaction.AmountEntry
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.UiText
import java.time.LocalDate
import java.time.YearMonth

/** 面板中间显示什么；都在同一张面板里替换，不叠第二层。 */
internal enum class PanelPage { HOME, AMOUNT, CATEGORIES, CALENDAR, TAGS, LEDGERS, TEXT }

/** 正在打字的内容。 */
internal enum class PanelText { MERCHANT, NOTE, NEW_TAG }

/**
 * 面板停在哪里：简版或全版、哪一页、滚到哪。和草稿放在一起，悬浮窗与小窗看到的一样，
 * 收起或撤销后回到原来的地方。
 */
@Stable
class PanelView internal constructor() {
    internal var isFull by mutableStateOf(false)
    internal var page by mutableStateOf(PanelPage.HOME)
    internal var text by mutableStateOf(PanelText.NOTE)
    internal var month: YearMonth by mutableStateOf(YearMonth.now())
    internal var newTag by mutableStateOf("")
    internal var newTagError by mutableStateOf<UiText?>(null)
    internal var isAddingTag = false

    /** 打开键盘后还没按过数字：第一个数字替换整个金额。 */
    internal var isAmountFresh by mutableStateOf(true)

    /** 上次系统键盘的高度。 */
    internal var keyboard = lastKeyboard
        set(value) {
            field = value
            lastKeyboard = value
        }

    internal var formScroll = 0

    /** 替换页滚到哪里，以及全部分类有没有滚到选中的那一项。 */
    internal var pageScroll = 0
    internal var isSelectedShown = false

    /** 日期排最左边的一天和它滑出去的像素，换窗口时不跳；换页后重新对准选中的日期。 */
    internal var firstDate: Pair<LocalDate, Int>? = null
    internal val listPositions = HashMap<String, Pair<Int, Int>>()

    internal fun openPage(next: PanelPage) {
        pendingText = null
        newTag = ""
        newTagError = null
        isAddingTag = false
        pageScroll = 0
        isSelectedShown = false
        firstDate = null
        isAmountFresh = true
        page = next
    }

    internal fun openText(field: PanelText) {
        openPage(PanelPage.TEXT)
        text = field
    }

    /** 悬浮窗里点了要打字的地方：等记账页接过去再打开。 */
    internal var pendingText: PanelText? = null

    internal fun openPendingText() {
        pendingText?.let(::openText)
    }

    private companion object {
        var lastKeyboard: Dp = 0.dp
    }

    /** 返回上一级：新标签回到标签页，其余回到主面板。 */
    internal fun back() = openPage(if (page == PanelPage.TEXT && text == PanelText.NEW_TAG) PanelPage.TAGS else PanelPage.HOME)
}

/** 记账前还缺什么；按钮上写出来，点它提示那一行。 */
internal enum class PanelNeed(@StringRes val label: Int, val block: String) {
    AMOUNT(R.string.panel_need_amount, "amount"),
    CATEGORY(R.string.panel_need_category, "category"),
    ACCOUNT(R.string.panel_need_account, "account"),
    FROM(R.string.panel_need_from, "account"),
    TO(R.string.panel_need_to, "to"),
    ;

    companion object {
        fun of(state: QuickAddUiState): PanelNeed? {
            val isTransfer = state.type == TransactionType.TRANSFER
            val amount = Money.parseToMinor(AmountEntry.forSaving(state.amountText))
            return when {
                amount == null || amount <= 0L -> AMOUNT
                !isTransfer && state.categories.none { it.id == state.categoryId } -> CATEGORY
                state.accounts.none { it.id == state.accountId } -> if (isTransfer) FROM else ACCOUNT
                isTransfer && (state.targetAccountId == null || state.targetAccountId == state.accountId ||
                    state.accounts.none { it.id == state.targetAccountId }) -> TO
                else -> null
            }
        }
    }
}

/** 金额下面的说明：只有可能重复需要用户决定，其余是灰字。 */
internal enum class PanelNotice(@StringRes val full: Int, @StringRes val short: Int) {
    DUPLICATE(R.string.panel_notice_duplicate, R.string.panel_notice_duplicate_short),
    MERGED(R.string.panel_notice_merged, R.string.panel_notice_merged_short),
    REFUND(R.string.panel_notice_refund, R.string.panel_notice_refund),
    ;

    companion object {
        fun of(state: QuickAddUiState): PanelNotice? {
            val payment = state.payment ?: return null
            return when {
                payment.isSuspectedDuplicate -> DUPLICATE
                payment.isCrossSourceMerged -> MERGED
                payment.isRefund && state.type == TransactionType.INCOME -> REFUND
                else -> null
            }
        }
    }
}

/** 分类是怎么预测出来的，短到能和分类名写在一行。 */
@StringRes
internal fun shortReason(reason: PredictionReason?): Int? = when (reason) {
    PredictionReason.MERCHANT_HISTORY_SECONDARY_CONFIRMED,
    PredictionReason.MERCHANT_HISTORY_PRIMARY_ONLY,
    PredictionReason.MERCHANT_LINK_PRIMARY_ONLY,
    -> R.string.panel_reason_merchant
    PredictionReason.KEYWORD_DICTIONARY_PRIMARY,
    PredictionReason.KEYWORD_DICTIONARY_SECONDARY,
    -> R.string.panel_reason_keyword
    PredictionReason.TIME_AMOUNT_HISTORY -> R.string.panel_reason_amount_time
    PredictionReason.TIME_HISTORY -> R.string.panel_reason_time
    PredictionReason.AMOUNT_HISTORY -> R.string.panel_reason_amount
    PredictionReason.RECENT_FREQUENT -> R.string.panel_reason_recent
    PredictionReason.REFUND_CATEGORY_FALLBACK -> R.string.panel_reason_refund
    PredictionReason.TRANSFER_NO_CATEGORY, PredictionReason.UNRESOLVED, null -> null
}
