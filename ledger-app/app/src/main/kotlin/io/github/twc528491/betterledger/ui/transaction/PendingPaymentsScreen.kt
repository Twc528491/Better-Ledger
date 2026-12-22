package io.github.twc528491.betterledger.ui.transaction

import io.github.twc528491.betterledger.ui.common.LedgerButton
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.sensing.PaymentChannelLabels
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.MultiSelection
import io.github.twc528491.betterledger.ui.common.SelectionCheckCircle
import io.github.twc528491.betterledger.ui.common.SelectionTopBar
import io.github.twc528491.betterledger.ui.common.amountColor
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticLongPress
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberMultiSelection
import io.github.twc528491.betterledger.ui.common.selectionHighlightColor
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActivity
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LedgerSpacing.md, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pluralStringResource(R.plurals.pending_banner_title, pendingCount, pendingCount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = stringResource(R.string.pending_banner_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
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
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = LedgerSpacing.md, top = 4.dp, bottom = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsNone,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_auto_off_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    text = stringResource(R.string.home_auto_off_banner_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                )
            }
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.home_auto_off_banner_dismiss),
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

/**
 * 待确认账单收件箱：
 * - 展示未处理的支付通知识别结果及 `SUSPECTED_DUPLICATE` / `CROSS_SOURCE_MERGED` / `REFUND` 标记；
 * - 点击记录拉起独立透明小窗 [QuickAddActivity] 完成确认/跨源合并入库；
 * - 支持单条忽略（可 Snackbar 撤销）、长按多选批量忽略、一键忽略全部，以及 7 天已处理记录清理。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PendingPaymentsScreen(container: AppContainer, navController: NavHostController) {
    val vm: PendingPaymentsViewModel = viewModel { PendingPaymentsViewModel(container) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticLight = rememberHapticLight()
    val hapticLongPress = rememberHapticLongPress()
    val hapticNavigation = rememberHapticNavigation()

    var selection by rememberMultiSelection()
    var confirmDismissIds by remember { mutableStateOf<List<String>?>(null) }

    val visibleIds = remember(state.items) { state.items.map { it.payment.id } }
    LaunchedEffect(visibleIds) { selection = selection.retain(visibleIds) }
    BackHandler(enabled = selection.active) { selection = MultiSelection.None }

    Scaffold(
        topBar = {
            if (selection.active) {
                SelectionTopBar(
                    count = selection.count,
                    allSelected = selection.allSelected(visibleIds),
                    onClose = { selection = MultiSelection.None },
                    onToggleAll = {
                        hapticLight()
                        selection = selection.toggleAll(visibleIds)
                    },
                ) {
                    TextButton(
                        onClick = { confirmDismissIds = selection.selectedIn(visibleIds) },
                        enabled = selection.count > 0,
                    ) {
                        Text(stringResource(R.string.pending_action_dismiss_selected))
                    }
                }
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.pending_title)) },
                    navigationIcon = {
                        IconButton(onClick = {
                            hapticNavigation()
                            navController.popBackStack()
                        }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                hapticLight()
                                vm.cleanupExpired { cleaned ->
                                    scope.launch {
                                        val msg = if (cleaned > 0) {
                                            context.resources.getQuantityString(
                                                R.plurals.pending_cleanup_done,
                                                cleaned,
                                                cleaned,
                                            )
                                        } else {
                                            context.getString(R.string.pending_cleanup_none)
                                        }
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CleaningServices,
                                contentDescription = stringResource(R.string.pending_action_cleanup),
                            )
                        }
                        if (state.items.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    hapticLight()
                                    confirmDismissIds = visibleIds
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DoneAll,
                                    contentDescription = stringResource(R.string.pending_action_dismiss_all),
                                )
                            }
                        }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            state.items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
                        modifier = Modifier.padding(horizontal = LedgerSpacing.lg),
                    ) {
                        EmptyState(
                            icon = Icons.Outlined.NotificationsNone,
                            title = stringResource(R.string.pending_empty_title),
                            subtitle = stringResource(R.string.pending_empty_subtitle),
                        )
                        FilledTonalButton(
                            onClick = {
                                hapticNavigation()
                                navController.navigate(Routes.AUTO_BOOKKEEPING)
                            },
                        ) {
                            Text(stringResource(R.string.pending_open_settings))
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(
                        start = LedgerSpacing.md,
                        top = LedgerSpacing.xs,
                        end = LedgerSpacing.md,
                        bottom = LedgerSpacing.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
                ) {
                    item(key = "hint") {
                        Text(
                            text = stringResource(
                                if (selection.active) R.string.pending_hint_selecting else R.string.pending_hint,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = LedgerSpacing.xxs),
                        )
                    }

                    items(state.items, key = { it.payment.id }) { item ->
                        val selected = item.payment.id in selection
                        PendingPaymentCard(
                            item = item,
                            selecting = selection.active,
                            selected = selected,
                            onOpenQuickAdd = {
                                hapticNavigation()
                                context.startActivity(QuickAddActivity.createIntent(context, item.payment.id))
                            },
                            onToggleSelect = {
                                hapticLight()
                                selection = selection.toggle(item.payment.id)
                            },
                            onLongPress = {
                                hapticLongPress()
                                selection = selection.longPress(item.payment.id)
                            },
                            onDismissSingle = {
                                hapticLight()
                                val id = item.payment.id
                                vm.dismissSingle(id) {
                                    scope.launch {
                                        val res = snackbarHostState.showSnackbar(
                                            message = context.getString(R.string.pending_dismissed_one),
                                            actionLabel = context.getString(R.string.action_undo),
                                            duration = SnackbarDuration.Short,
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            vm.reopen(id)
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    confirmDismissIds?.let { ids ->
        val count = ids.size
        AlertDialog(
            onDismissRequest = { confirmDismissIds = null },
            title = {
                Text(pluralStringResource(R.plurals.pending_dismiss_batch_title, count, count))
            },
            text = { Text(stringResource(R.string.pending_dismiss_batch_message)) },
            confirmButton = {
                LedgerButton(
                    onClick = {
                        confirmDismissIds = null
                        selection = MultiSelection.None
                        vm.dismissBatch(ids) { dismissedCount ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.resources.getQuantityString(
                                        R.plurals.pending_dismissed_batch,
                                        dismissedCount,
                                        dismissedCount,
                                    ),
                                )
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.pending_action_dismiss))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDismissIds = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PendingPaymentCard(
    item: PendingPaymentListItem,
    selecting: Boolean,
    selected: Boolean,
    onOpenQuickAdd: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onDismissSingle: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val payment = item.payment
    val channelLabel = PaymentChannelLabels.displayName(context, payment.channelKey)
    val amountPrefix = when (payment.predictedType) {
        TransactionType.EXPENSE -> "-"
        TransactionType.INCOME -> "+"
        TransactionType.TRANSFER -> "⇄ "
    }
    val amountDisplay = "$amountPrefix${Money.formatWithCurrency(payment.amount, payment.currency)}"
    val timeText = remember(payment.occurredAt, locale) {
        formatOccurredTime(payment.occurredAt, locale)
    }
    val typeText = when (payment.predictedType) {
        TransactionType.EXPENSE -> stringResource(R.string.type_expense)
        TransactionType.INCOME -> stringResource(R.string.type_income)
        TransactionType.TRANSFER -> stringResource(R.string.type_transfer)
    }
    val accountSummary = when {
        payment.predictedType == TransactionType.TRANSFER -> {
            val from = item.accountName ?: stringResource(R.string.label_not_selected)
            val to = item.targetAccountName ?: stringResource(R.string.label_not_selected)
            "$from → $to"
        }
        else -> item.accountName
    }
    val metaLine = buildList {
        add(typeText)
        add(channelLabel)
        if (payment.predictedType != TransactionType.TRANSFER) {
            add(item.categoryLabel ?: stringResource(R.string.pending_category_unassigned))
        }
        if (!accountSummary.isNullOrBlank()) add(accountSummary)
        item.ledgerName?.let { add(it) }
    }.joinToString(" · ")

    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) selectionHighlightColor() else cardColor(),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                onClick = { if (selecting) onToggleSelect() else onOpenQuickAdd() },
                onLongClick = { if (!selecting) onLongPress() },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LedgerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
            ) {
                if (selecting) {
                    SelectionCheckCircle(selected = selected)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.merchantDisplay ?: channelLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = timeText,
                        style = LedgerNumerals.of(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = amountDisplay,
                    style = LedgerNumerals.of(MaterialTheme.typography.titleMedium),
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor(payment.predictedType),
                )
            }

            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // 标记徽章：疑似重复 / 跨源合并 / 退款
            if (payment.isSuspectedDuplicate || payment.isCrossSourceMerged || payment.isRefund) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xxs),
                ) {
                    if (payment.isSuspectedDuplicate) {
                        PendingFlagBadge(
                            text = stringResource(R.string.notif_payment_flag_duplicate),
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    if (payment.isCrossSourceMerged) {
                        PendingFlagBadge(
                            text = stringResource(R.string.notif_payment_flag_merged),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    if (payment.isRefund) {
                        PendingFlagBadge(
                            text = stringResource(R.string.notif_payment_flag_refund),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            if (payment.isCrossSourceMerged && !payment.mergedSourceSummary.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = payment.mergedSourceSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }

            if (!selecting) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismissSingle) {
                        Text(stringResource(R.string.pending_action_dismiss))
                    }
                    FilledTonalButton(onClick = onOpenQuickAdd) {
                        Text(
                            stringResource(
                                if (payment.isCrossSourceMerged) {
                                    R.string.pending_action_confirm_merge
                                } else {
                                    R.string.pending_action_confirm
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingFlagBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        color = contentColor,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

private fun formatOccurredTime(occurredAt: Long, locale: java.util.Locale): String {
    val zone = ZoneId.systemDefault()
    val zoned = Instant.ofEpochMilli(occurredAt).atZone(zone)
    val dateLabel = DateLabels.shortDate(zoned.toLocalDate(), LocalDate.now(zone), locale)
    val timeLabel = DateTimeFormatter.ofPattern("HH:mm", locale).format(zoned)
    return "$dateLabel $timeLabel"
}
