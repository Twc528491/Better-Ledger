package io.github.twc528491.betterledger.ui.transaction

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.sensing.PaymentChannelLabels
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.EntryRow
import io.github.twc528491.betterledger.ui.common.Hairline
import io.github.twc528491.betterledger.ui.common.InlineTextButton
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.MultiSelection
import io.github.twc528491.betterledger.ui.common.PageTextAction
import io.github.twc528491.betterledger.ui.common.SecondaryButton
import io.github.twc528491.betterledger.ui.common.SelectionTopBar
import io.github.twc528491.betterledger.ui.common.TonalIconBadge
import io.github.twc528491.betterledger.ui.common.accountMoney
import io.github.twc528491.betterledger.ui.common.amountText
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.noticeColor
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticLongPress
import io.github.twc528491.betterledger.ui.common.rememberMultiSelection
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.transferColor
import io.github.twc528491.betterledger.ui.common.transferContainerColor
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActivity
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.map

/**
 * 首页与账单页共用的待确认账单提示横幅（仅在 `pendingCount > 0` 时展示）。
 */
@Composable
fun PendingPaymentsBanner(
    pendingCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pendingCount <= 0) return
    NoticeRow(
        text = pluralStringResource(R.plurals.pending_banner_title, pendingCount, pendingCount),
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            LedgerIcons.ChevronRight, null,
            Modifier.padding(end = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 一行提示：左侧小圆点，上下各一条细线，整行可点。 */
@Composable
private fun NoticeRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, trailing: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = PageMargin)) {
        Hairline()
        Row(
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).background(overspendColor(), CircleShape))
            Text(text, Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            trailing()
        }
        Hairline()
    }
}

/**
 * 首页提示：已授予「通知使用权」但「实时记账」开关还是关着，此时付款通知不会被识别。
 */
@Composable
fun AutoBookkeepingOffBanner(
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NoticeRow(stringResource(R.string.home_auto_off_banner_title), onOpen, modifier) {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_auto_off_banner_dismiss)) }
    }
}

/** 待确认：点一行打开付款面板，行尾“忽略”可以撤销；长按多选。 */
@Composable
fun PendingPaymentsScreen(container: AppContainer, navController: NavHostController) {
    val vm: PendingPaymentsViewModel = viewModel { PendingPaymentsViewModel(container) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val coordinator = container.sensingCoordinator
    val autoEnabled by coordinator.autoBookkeepingEnabled.collectAsStateWithLifecycle(initialValue = true)
    val baseCurrency by remember { container.ledgerRepository.currentLedger.map { it?.baseCurrency } }
        .collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current
    val undo = rememberUndoRunner()
    val hapticLight = rememberHapticLight()
    val hapticLongPress = rememberHapticLongPress()

    var selection by rememberMultiSelection()
    var dismissing by remember { mutableStateOf(false) }
    val visibleIds = remember(state.items) { state.items.map { it.payment.id } }
    LaunchedEffect(state) { if (!state.loading) selection = selection.retain(visibleIds) }
    BackHandler(enabled = selection.active) { selection = MultiSelection.None }

    // 实际一笔都没忽略（刚好在别处记了账）时不提示；写入失败时保留选择，可以直接再试。
    fun ignore(ids: List<String>) {
        if (dismissing || ids.isEmpty()) return
        dismissing = true
        undo.run(
            action = { coordinator.dismissBatch(ids).also { dismissing = false } },
            undo = { ignored -> ignored.map { coordinator.reopenPending(it) }.firstOrNull { it.isFailure } ?: Result.success(Unit) },
            message = { ignored ->
                ignored.size.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.pending_dismissed_batch, it, it) }
            },
            failed = R.string.pending_dismiss_failed,
            onDone = { selection = MultiSelection.None },
        )
    }

    LedgerSubPage(
        title = stringResource(R.string.pending_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = !state.loading,
        actions = {
            if (state.items.isNotEmpty()) PageTextAction(stringResource(R.string.pending_action_dismiss_all)) { ignore(visibleIds) }
        },
        topBar = if (!selection.active) null else {
            {
                SelectionTopBar(
                    count = selection.count,
                    allSelected = selection.allSelected(visibleIds),
                    onClose = { selection = MultiSelection.None },
                    onToggleAll = {
                        hapticLight()
                        selection = selection.toggleAll(visibleIds)
                    },
                ) {
                    TextButton(onClick = { ignore(selection.selectedIn(visibleIds)) }, enabled = selection.count > 0 && !dismissing) {
                        Text(stringResource(R.string.pending_action_dismiss))
                    }
                }
            }
        },
    ) {
        if (state.items.isEmpty()) item(key = "empty") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(
                    icon = LedgerIcons.Inbox,
                    title = stringResource(R.string.pending_empty_title),
                    subtitle = stringResource(R.string.pending_empty_subtitle),
                )
                if (!autoEnabled) {
                    SecondaryButton(stringResource(R.string.pending_open_settings), { navController.navigate(Routes.AUTO_BOOKKEEPING) })
                }
            }
        }
        items(state.items, key = { it.payment.id }) { item ->
            val id = item.payment.id
            PendingPaymentRow(
                item = item,
                baseCurrency = baseCurrency,
                selected = if (selection.active) id in selection else null,
                onClick = {
                    hapticLight()
                    if (selection.active) selection = selection.toggle(id)
                    else context.startActivity(QuickAddActivity.createIntent(context, id))
                },
                onLongClick = {
                    if (selection.active) hapticLight() else hapticLongPress()
                    selection = selection.longPress(id)
                },
                onIgnore = { ignore(listOf(id)) },
            )
        }
    }
}

/** 标题写商家，没有商家时写付款渠道；没有预选分类时写“待选分类”，圆标用中性图标。 */
@Composable
private fun PendingPaymentRow(
    item: PendingPaymentListItem,
    baseCurrency: String?,
    selected: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onIgnore: () -> Unit,
) {
    val context = LocalContext.current
    val payment = item.payment
    val transfer = payment.predictedType == TransactionType.TRANSFER
    val title = item.merchantDisplay ?: PaymentChannelLabels.displayName(context, payment.channelKey)
    val unselected = stringResource(R.string.label_not_selected)
    val subtitle = buildList {
        if (transfer) {
            add("${item.accountName ?: unselected} → ${item.targetAccountName ?: unselected}")
        } else {
            add(item.category?.name ?: stringResource(R.string.pending_category_unassigned))
            item.accountName?.let(::add)
        }
        add(occurredText(payment.occurredAt))
        item.ledgerName?.let(::add)
    }.joinToString(" · ")
    val signed = if (payment.predictedType == TransactionType.EXPENSE) -payment.amount else payment.amount
    EntryRow(
        title = title,
        subtitle = subtitle,
        type = payment.predictedType,
        amountText = accountMoney(signed, payment.currency, baseCurrency, explicitPlus = payment.predictedType == TransactionType.INCOME),
        badge = {
            val category = item.category
            when {
                transfer -> TonalIconBadge(LedgerIcons.Transfer, transferContainerColor(), transferColor(), null)
                category == null -> TonalIconBadge(LedgerIcons.Help, fillColor(), MaterialTheme.colorScheme.onSurfaceVariant, null)
                else -> CategoryBadge(category.name, category.type, visualKey = category.id, iconKey = category.iconKey)
            }
        },
        onClick = onClick,
        clickLabel = stringResource(R.string.pending_open),
        onLongClick = onLongClick,
        onLongClickLabel = stringResource(R.string.tx_multi_select),
        selected = selected,
        trailing = {
            InlineTextButton(
                stringResource(R.string.pending_action_dismiss), title, MaterialTheme.colorScheme.onSurfaceVariant, onIgnore,
            )
        },
        below = if (!payment.isSuspectedDuplicate && !payment.isCrossSourceMerged && !payment.isRefund) null else {
            { PendingFlags(payment) }
        },
    )
}

/** “疑似重复”“跨源合并”“退款”标记，以及合并线索。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingFlags(payment: PendingPayment) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (payment.isSuspectedDuplicate) PendingFlag(R.string.notif_payment_flag_duplicate, noticeColor(), overspendColor())
            if (payment.isCrossSourceMerged) PendingFlag(R.string.notif_payment_flag_merged, colors.primaryContainer, colors.onPrimaryContainer)
            if (payment.isRefund) PendingFlag(R.string.notif_payment_flag_refund, fillColor(), colors.onSurfaceVariant)
        }
        val clue = payment.mergedSourceSummary
        if (payment.isCrossSourceMerged && !clue.isNullOrBlank()) {
            Text(clue, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PendingFlag(@StringRes text: Int, container: Color, content: Color) = Text(
    stringResource(text),
    Modifier.background(container, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.Medium,
    color = content,
)

/** 今天的写时间，更早的写日期。 */
@Composable
private fun occurredText(occurredAt: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val time = Instant.ofEpochMilli(occurredAt).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    return if (time.toLocalDate() == today) DateTimeFormatter.ofPattern("HH:mm", locale).format(time)
    else DateLabels.shortDate(time.toLocalDate(), today, locale)
}
