package io.github.twc528491.betterledger.ui.quickadd

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AssistChip
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.twc528491.betterledger.LedgerApplication
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.sensing.PaymentChannelLabels
import io.github.twc528491.betterledger.ui.common.AccountBadge
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.accountTypeLabel
import io.github.twc528491.betterledger.ui.common.amountColor
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.expenseContainerColor
import io.github.twc528491.betterledger.ui.common.incomeContainerColor
import io.github.twc528491.betterledger.ui.common.insetColor
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticSave
import io.github.twc528491.betterledger.ui.common.transferContainerColor
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.domain.prediction.PredictionReason
import io.github.twc528491.betterledger.ui.transaction.BeforeCalibrationSwitch
import io.github.twc528491.betterledger.ui.transaction.accountStartsLaterText
import io.github.twc528491.betterledger.ui.transaction.CategorySelection
import androidx.annotation.StringRes
import io.github.twc528491.betterledger.ui.transaction.DateWheelSheet
import io.github.twc528491.betterledger.ui.transaction.EntryPickerOption
import io.github.twc528491.betterledger.ui.transaction.EntryPickerSheet
import io.github.twc528491.betterledger.ui.transaction.MerchantChoices
import io.github.twc528491.betterledger.util.AppLanguage
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.asString
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 独立透明快速记账浮层 Activity（Android 15/16 合规 + 锁屏禁弹 + 安全锁盲记）：
 * - 在 Manifest 中配置 `excludeFromRecents="true"`、`taskAffinity=""`、`launchMode="singleInstance"`；
 * - 保存、忽略或取消后直接 `finish()`，绝不拉起或切入 `MainActivity`；
 * - 锁屏态下（`isKeyguardLocked || isDeviceLocked`）立刻关闭，记录保留在通知与待确认列表；
 * - 全程绝不展示账户余额、本月支出或任何历史账单；安全锁开启时隐藏已有商家选择列表与自动补全。
 */
class QuickAddActivity : ComponentActivity() {

    private lateinit var viewModel: QuickAddViewModel
    private val activePaymentId = mutableStateOf<String?>(null)
    private val reloadNonce = mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 锁屏禁弹：锁屏状态下立刻关闭，绝不展示记账小窗。
        if (isDeviceLocked()) {
            finish()
            return
        }

        val paymentId = intent?.getStringExtra(EXTRA_PAYMENT_ID)?.takeIf { it.isNotBlank() }
        if (paymentId == null) {
            finish()
            return
        }
        activePaymentId.value = paymentId

        val container = (application as LedgerApplication).container
        viewModel = ViewModelProvider(
            this,
            viewModelFactory { initializer { QuickAddViewModel(container) } },
        )[QuickAddViewModel::class.java]

        // 安全锁开启时同步阻止系统截取小窗缩略图/截屏（与 MainActivity 策略一致）。
        lifecycleScope.launch {
            container.settings.securityLockEnabled.collect { enabled ->
                applyRecentsPrivacy(enabled)
            }
        }

        enableEdgeToEdge()
        val appearance = combine(
            container.settings.themeMode,
            container.settings.colorPalette,
        ) { mode, palette -> QuickAddAppearance(mode, palette) }

        setContent {
            val currentAppearance by appearance.collectAsStateWithLifecycle(initialValue = null)
            val currentPaymentId by activePaymentId
            val currentReloadNonce by reloadNonce
            LaunchedEffect(currentPaymentId, currentReloadNonce) {
                val id = currentPaymentId ?: return@LaunchedEffect
                viewModel.load(
                    id, forceReload = true, chosenCategoryId = intent?.getStringExtra(EXTRA_CATEGORY_ID),
                )
            }
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            currentAppearance?.let { (themeMode, palette) ->
                LedgerTheme(mode = themeMode, palette = palette) {
                    QuickAddOverlay(
                        state = uiState,
                        actions = viewModel,
                        onFinish = { finish() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isDeviceLocked()) {
            finish()
            return
        }
        val paymentId = intent.getStringExtra(EXTRA_PAYMENT_ID)?.takeIf { it.isNotBlank() } ?: return
        activePaymentId.value = paymentId
        reloadNonce.intValue += 1
    }

    override fun onResume() {
        super.onResume()
        if (isDeviceLocked()) {
            finish()
        }
    }

    private fun isDeviceLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked || km.isDeviceLocked
    }

    private fun applyRecentsPrivacy(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        const val EXTRA_PAYMENT_ID = "extra_payment_id"
        private const val EXTRA_CATEGORY_ID = "extra_category_id"

        fun createIntent(context: Context, paymentId: String, chosenCategoryId: String? = null): Intent =
            Intent(context, QuickAddActivity::class.java).apply {
                putExtra(EXTRA_PAYMENT_ID, paymentId)
                putExtra(EXTRA_CATEGORY_ID, chosenCategoryId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}

private data class QuickAddAppearance(
    val themeMode: ThemeMode,
    val palette: ColorPalette,
)

/** 小窗卡片默认高度上限占屏幕高度的比例（紧凑态约 40%）；展开「更多」后放宽。 */
private const val COMPACT_MAX_HEIGHT_FRACTION = 0.45f
private const val EXPANDED_MAX_HEIGHT_FRACTION = 0.85f
private const val EXIT_ANIMATION_MS = 220L

/** Compose 界面测试用的节点标记。 */
internal object QuickAddTestTags {
    const val CARD = "quick_add_card"
    const val EXPAND_TOGGLE = "quick_add_expand_toggle"
    const val ADVANCED = "quick_add_advanced"
    const val SAVE = "quick_add_save"
    const val DISMISS = "quick_add_dismiss"
    const val AMOUNT = "quick_add_amount"
    fun quickPick(categoryId: String) = "quick_add_pick_$categoryId"
}

/**
 * 记账小窗：贴着屏幕顶部（状态栏下方）从上方滑入的紧凑卡片，与从顶部弹出的付款横幅方向一致。
 * 默认只显示金额 / 类型 / 来源、预测分类 + 常用分类快选、账户和「忽略 / 记账」；
 * 其余字段（账本、类型、完整分类、日期、商家、标签、备注）收在「更多」里。
 */
@Composable
internal fun QuickAddOverlay(
    state: QuickAddUiState,
    actions: QuickAddActions,
    onFinish: () -> Unit,
    startExpanded: Boolean = false,
    animateEntrance: Boolean = true,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val hapticLight = rememberHapticLight()
    val hapticSave = rememberHapticSave()

    var showLedgerMenu by remember { mutableStateOf(false) }
    var showAccountPicker by remember { mutableStateOf(false) }
    var pickTargetAccount by remember { mutableStateOf(false) }
    var showMerchantPicker by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(startExpanded) }

    // 进入时从上方滑入；关闭（保存 / 忽略 / 点空白 / 返回）时先滑出再 finish。
    var visible by remember { mutableStateOf(!animateEntrance) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val requestClose: () -> Unit = {
        if (!closing) {
            closing = true
            visible = false
        }
    }
    LaunchedEffect(state.finished) { if (state.finished) requestClose() }
    LaunchedEffect(closing) {
        if (closing) {
            delay(EXIT_ANIMATION_MS)
            onFinish()
        }
    }
    BackHandler(onBack = requestClose)

    val maxHeight = screenHeight * if (expanded) EXPANDED_MAX_HEIGHT_FRACTION else COMPACT_MAX_HEIGHT_FRACTION

    // 外层透明容器：点空白遮罩区域关闭小窗，绝不拉起 MainActivity。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = requestClose,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .testTag(QuickAddTestTags.CARD)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
            ) {
                when {
                    state.loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    state.notFound || state.alreadyHandled -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(LedgerSpacing.lg),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.md),
                        ) {
                            Text(
                                text = stringResource(
                                    if (state.alreadyHandled) R.string.quick_add_already_handled
                                    else R.string.quick_add_not_found,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Button(onClick = requestClose, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.action_close))
                            }
                        }
                    }

                    else -> {
                        QuickAddSheetBody(
                            state = state,
                            actions = actions,
                            expanded = expanded,
                            onExpandedChange = { expanded = it },
                            showLedgerMenu = showLedgerMenu,
                            onShowLedgerMenu = { showLedgerMenu = it },
                            onOpenAccountPicker = { isTarget ->
                                pickTargetAccount = isTarget
                                showAccountPicker = true
                            },
                            onOpenMerchantPicker = {
                                if (!state.blindMode) showMerchantPicker = true
                            },
                            onOpenTagPicker = { showTagPicker = true },
                            onOpenDatePicker = { showDatePicker = true },
                            onDismissPayment = {
                                hapticLight()
                                actions.dismissPayment()
                            },
                            onSave = {
                                hapticSave()
                                actions.save()
                            },
                            onClose = requestClose,
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        DateWheelSheet(
            initialTime = state.time,
            onDismiss = { showDatePicker = false },
            onConfirm = { picked ->
                actions.setTime(picked)
                showDatePicker = false
            },
        )
    }

    if (showAccountPicker) {
        val otherAccountId = if (pickTargetAccount) state.accountId else state.targetAccountId
        EntryPickerSheet(
            title = if (state.type == TransactionType.TRANSFER) {
                stringResource(if (pickTargetAccount) R.string.add_choose_to_account else R.string.add_choose_from_account)
            } else {
                stringResource(R.string.add_choose_account)
            },
            subtitle = if (state.type == TransactionType.TRANSFER) {
                stringResource(R.string.add_accounts_must_differ)
            } else {
                null
            },
            // 严禁展示任何账户余额，仅展示账户名、类型与币种。
            options = state.accounts
                .filter { state.type != TransactionType.TRANSFER || it.id != otherAccountId }
                .map { account ->
                    EntryPickerOption(
                        id = account.id,
                        title = account.name,
                        detail = "${accountTypeLabel(account.type)} · ${account.currency}",
                        leading = { AccountBadge(account.type, sizeDp = 36) },
                        selected = account.id == if (pickTargetAccount) state.targetAccountId else state.accountId,
                    )
                },
            onPick = { id ->
                if (pickTargetAccount) actions.setTargetAccountId(id) else actions.setAccountId(id)
                showAccountPicker = false
            },
            onDismiss = { showAccountPicker = false },
        )
    }

    // 盲记硬红线：仅当安全锁未开启（!state.blindMode）时才允许打开已有商家列表。
    if (showMerchantPicker && !state.blindMode && state.type != TransactionType.TRANSFER) {
        val allCats = state.expenseCategories + state.incomeCategories
        val root = allCats.firstOrNull { it.id == state.selectedRootId }
        val pool = if (state.merchantOptions.isNotEmpty()) state.merchantOptions else state.merchants
        val items = remember(pool, state.merchantId) {
            MerchantChoices.distinctByName(pool, state.merchantId)
        }
        EntryPickerSheet(
            title = stringResource(R.string.add_choose_merchant),
            subtitle = root?.let { stringResource(R.string.add_merchants_in_category, it.name) },
            options = items.map { merchant ->
                EntryPickerOption(
                    id = merchant.id,
                    title = merchant.name,
                    emoji = merchant.name.trim().take(1),
                    selected = merchant.id == state.merchantId,
                )
            },
            addLabel = stringResource(R.string.add_new),
            clearLabel = stringResource(R.string.add_no_merchant),
            onClear = {
                actions.clearMerchant()
                showMerchantPicker = false
            },
            onPick = { id ->
                actions.pickExistingMerchant(id)
                showMerchantPicker = false
            },
            onAdd = { name, done -> actions.addMerchant(name, done) },
            onDismiss = { showMerchantPicker = false },
            closeOnAddSuccess = true,
        )
    }

    if (showTagPicker) {
        EntryPickerSheet(
            title = stringResource(R.string.add_choose_tags),
            subtitle = stringResource(R.string.add_tags_hint),
            options = state.tags.map { tag ->
                EntryPickerOption(
                    id = tag.id,
                    title = tag.name,
                    emoji = "#",
                    selected = tag.id in state.selectedTagIds,
                )
            },
            onPick = {},
            multiSelect = true,
            onDone = { ids ->
                actions.setSelectedTagIds(ids)
                showTagPicker = false
            },
            addLabel = stringResource(R.string.add_new),
            onAdd = { name, done -> actions.addTag(name, done) },
            onDismiss = { showTagPicker = false },
        )
    }

    // 补记早于账户初始时间：复用与 AddTransactionScreen 一致的确认弹窗。
    if (state.accountsStartingLater.isNotEmpty()) {
        val billDate = DateLabels.fullDate(TimeUtils.localDateOf(state.pendingBillTime), locale)
        AlertDialog(
            onDismissRequest = actions::dismissMoveAccountStart,
            title = { Text(stringResource(R.string.add_move_start_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                    state.accountsStartingLater.forEach { Text(accountStartsLaterText(it, state.pendingBillTime)) }
                    Text(
                        stringResource(
                            if (state.startMoveKeepsBalance) R.string.add_move_start_effect_calibrated
                            else R.string.add_move_start_effect,
                            billDate,
                        ),
                    )
                }
            },
            confirmButton = {
                Button(onClick = actions::confirmMoveAccountStart) {
                    Text(stringResource(R.string.add_move_start_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = actions::dismissMoveAccountStart) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun QuickAddSheetBody(
    state: QuickAddUiState,
    actions: QuickAddActions,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    showLedgerMenu: Boolean,
    onShowLedgerMenu: (Boolean) -> Unit,
    onOpenAccountPicker: (Boolean) -> Unit,
    onOpenMerchantPicker: () -> Unit,
    onOpenTagPicker: () -> Unit,
    onOpenDatePicker: () -> Unit,
    onDismissPayment: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val payment = state.payment ?: return
    val currentLedger = state.ledgers.firstOrNull { it.id == state.ledgerId }
    val channelLabel = PaymentChannelLabels.displayName(context, payment.channelKey)
    val categoriesForType = when (state.type) {
        TransactionType.EXPENSE -> state.expenseCategories
        TransactionType.INCOME -> state.incomeCategories
        TransactionType.TRANSFER -> emptyList()
    }
    val roots = remember(categoriesForType) { CategorySelection.roots(categoriesForType) }
    val selectedCategory = categoriesForType.firstOrNull { it.id == state.categoryId }
    val accountName = state.accounts.firstOrNull { it.id == state.accountId }?.name
    val targetAccountName = state.accounts.firstOrNull { it.id == state.targetAccountId }?.name
    val tagSep = stringResource(R.string.add_tag_separator)
    val selectedTagSummary = remember(state.tags, state.selectedTagIds, tagSep) {
        state.tags.filter { it.id in state.selectedTagIds }.joinToString(tagSep) { it.name }
    }
    val firstRow = remember(state.candidateCategories, state.secondaryQuickPicks, state.categoryId, categoriesForType) {
        QuickAddCategories.firstRow(
            categoriesForType, state.candidateCategories, state.secondaryQuickPicks, state.categoryId,
        )
    }
    val secondRow = remember(state.candidateCategories, state.secondaryQuickPicks) {
        QuickAddCategories.secondRow(state.candidateCategories, state.secondaryQuickPicks)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LedgerSpacing.md, vertical = LedgerSpacing.sm),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
        ) {
            // 特殊标记横幅：疑似重复 / 跨源合并 / 退款（紧凑形式，最多两行）
            if (payment.isSuspectedDuplicate) {
                FlagBanner(
                    icon = Icons.Outlined.WarningAmber,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    text = stringResource(R.string.quick_add_banner_duplicate),
                )
            }
            if (payment.isCrossSourceMerged) {
                val mergeText = payment.mergedSourceSummary?.takeIf { it.isNotBlank() }?.let {
                    stringResource(R.string.quick_add_banner_merged_with_summary, it)
                } ?: stringResource(R.string.quick_add_banner_merged)
                FlagBanner(
                    icon = Icons.Outlined.Info,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    text = mergeText,
                )
            }
            if (payment.isRefund) {
                FlagBanner(
                    icon = Icons.Outlined.WarningAmber,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    text = stringResource(R.string.quick_add_banner_refund),
                )
            }

            // 第一行：类型 · 来源 · 商户（单行）+ 关闭
            val amountTint = amountColor(state.type)
            val typeLabel = when (state.type) {
                TransactionType.EXPENSE -> stringResource(R.string.type_expense)
                TransactionType.INCOME -> stringResource(R.string.type_income)
                TransactionType.TRANSFER -> stringResource(R.string.type_transfer)
            }
            val merchantSummary = state.merchantText.trim().takeIf { it.isNotEmpty() && state.type != TransactionType.TRANSFER }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = amountTint,
                )
                Text(
                    text = listOfNotNull(channelLabel.takeIf { it.isNotBlank() }, merchantSummary).joinToString(" · ")
                        .let { if (it.isEmpty()) "" else "  $it" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            }

            // 金额编辑面板（使用等宽数字 tnum，语义色容器）
            val amountContainer = when (state.type) {
                TransactionType.EXPENSE -> expenseContainerColor()
                TransactionType.INCOME -> incomeContainerColor()
                TransactionType.TRANSFER -> transferContainerColor()
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = amountContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LedgerSpacing.md, vertical = LedgerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
                ) {
                    if (state.type != TransactionType.TRANSFER && selectedCategory != null) {
                        CategoryBadge(
                            name = selectedCategory.name,
                            type = selectedCategory.type,
                            visualKey = selectedCategory.id,
                            iconKey = selectedCategory.iconKey,
                            sizeDp = 36,
                        )
                    }
                    Text(
                        text = Money.symbolFor(state.baseCurrency),
                        style = LedgerNumerals.of(MaterialTheme.typography.headlineSmall),
                        fontWeight = FontWeight.SemiBold,
                        color = amountTint,
                    )
                    BasicTextField(
                        value = state.amountText,
                        onValueChange = actions::setAmountText,
                        singleLine = true,
                        textStyle = LedgerNumerals.of(MaterialTheme.typography.headlineSmall).copy(
                            color = amountTint,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        cursorBrush = SolidColor(amountTint),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(QuickAddTestTags.AMOUNT),
                    )
                }
            }

            // 分类：预测分类（已选中）+ 一行候选快选；选中的一级分类还有其他子分类时，下一行直接给出。
            if (state.type != TransactionType.TRANSFER) {
                Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                    CategoryHeadline(state, CategorySelection.label(categoriesForType, state.categoryId))
                    if (roots.isEmpty()) {
                        Text(
                            text = stringResource(R.string.add_no_categories),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            items(firstRow, key = { it.category.id }) { choice ->
                                val category = choice.category
                                CategoryChip(
                                    category = category,
                                    label = choice.label,
                                    selected = state.categoryId == category.id,
                                    onClick = {
                                        if (category.parentId == null) actions.selectPrimaryCategory(category.id)
                                        else actions.selectSecondaryCategory(category.id)
                                    },
                                    modifier = Modifier.testTag(QuickAddTestTags.quickPick(category.id)),
                                )
                            }
                            if (categoriesForType.size > firstRow.size) {
                                item(key = "all_categories") {
                                    AssistChip(
                                        onClick = { onExpandedChange(true) },
                                        label = { Text(stringResource(R.string.quick_add_all_categories)) },
                                    )
                                }
                            }
                        }
                    }
                    val selectedRootId = state.selectedRootId
                    if (selectedRootId != null && secondRow.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                            contentPadding = PaddingValues(top = 2.dp),
                        ) {
                            item(key = "direct_root") {
                                FilterChip(
                                    selected = state.categoryId == selectedRootId,
                                    onClick = { actions.selectPrimaryCategory(selectedRootId) },
                                    label = { Text(stringResource(R.string.add_direct_root)) },
                                )
                            }
                            items(secondRow, key = { it.id }) { child ->
                                FilterChip(
                                    selected = state.categoryId == child.id,
                                    onClick = { actions.selectSecondaryCategory(child.id) },
                                    label = { Text(child.name) },
                                )
                            }
                        }
                    }
                }
            }

            // 账户（转账含转入账户）+「更多」展开按钮 —— 严禁显示任何账户余额
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
            ) {
                if (state.type == TransactionType.TRANSFER) {
                    CompactFieldButton(
                        label = stringResource(R.string.add_field_from_account),
                        value = accountName,
                        placeholder = stringResource(R.string.add_placeholder_choose),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenAccountPicker(false) },
                    )
                    CompactFieldButton(
                        label = stringResource(R.string.add_field_to_account),
                        value = targetAccountName,
                        placeholder = stringResource(R.string.add_placeholder_choose),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenAccountPicker(true) },
                    )
                } else {
                    CompactFieldButton(
                        label = stringResource(R.string.add_field_account),
                        value = accountName,
                        placeholder = stringResource(R.string.add_placeholder_choose),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenAccountPicker(false) },
                    )
                }
                TextButton(
                    onClick = { onExpandedChange(!expanded) },
                    modifier = Modifier.testTag(QuickAddTestTags.EXPAND_TOGGLE),
                ) {
                    Text(stringResource(if (expanded) R.string.quick_add_less else R.string.quick_add_more))
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // 「更多」：账本、类型、完整分类、日期、商家、标签、备注
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(QuickAddTestTags.ADVANCED),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
                ) {
                    // 账本切换（多个账本时）
                    if (state.ledgers.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.quick_add_ledger_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Box {
                                Surface(
                                    onClick = { onShowLedgerMenu(true) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = currentLedger?.name
                                                ?: stringResource(R.string.home_default_ledger_name),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.ArrowDropDown,
                                            contentDescription = stringResource(R.string.home_switch_ledger),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showLedgerMenu,
                                    onDismissRequest = { onShowLedgerMenu(false) },
                                ) {
                                    state.ledgers.forEach { ledger ->
                                        DropdownMenuItem(
                                            text = { Text("${ledger.name} (${ledger.baseCurrency})") },
                                            onClick = {
                                                onShowLedgerMenu(false)
                                                actions.selectLedger(ledger.id)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 交易类型切换：支出 / 收入 / 转账
                    val types = listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        types.forEachIndexed { index, txType ->
                            SegmentedButton(
                                selected = state.type == txType,
                                onClick = { actions.setType(txType) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = types.size),
                            ) {
                                Text(
                                    text = when (txType) {
                                        TransactionType.EXPENSE -> stringResource(R.string.type_expense)
                                        TransactionType.INCOME -> stringResource(R.string.type_income)
                                        TransactionType.TRANSFER -> stringResource(R.string.type_transfer)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 完整一级分类
                    if (state.type != TransactionType.TRANSFER && roots.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                            Text(
                                text = stringResource(R.string.add_root_categories),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                                contentPadding = PaddingValues(vertical = 2.dp),
                            ) {
                                items(roots, key = { it.id }) { root ->
                                    CategoryChip(
                                        category = root,
                                        selected = state.selectedRootId == root.id,
                                        onClick = { actions.selectPrimaryCategory(root.id) },
                                    )
                                }
                            }
                        }
                    }

                    // 日期
                    CompactFieldButton(
                        label = stringResource(R.string.add_field_date),
                        value = TimeUtils.localDateOf(state.time).toString(),
                        placeholder = stringResource(R.string.add_placeholder_choose),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenDatePicker,
                    )
                    if (state.sameDayCalibration.isVisible) {
                        BeforeCalibrationSwitch(state.isBeforeCalibration, actions::setBeforeCalibration)
                    }

                    // 商家输入/选择区（严格遵守安全锁盲记规则）
                    if (state.type != TransactionType.TRANSFER) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = cardColor(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(LedgerSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (state.blindMode) Icons.Outlined.Lock else Icons.Outlined.Storefront,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.add_field_merchant),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (!state.blindMode) {
                                        TextButton(
                                            onClick = onOpenMerchantPicker,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(stringResource(R.string.quick_add_pick_existing_merchant))
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = state.merchantText,
                                    onValueChange = actions::setMerchantText,
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    placeholder = {
                                        Text(stringResource(R.string.quick_add_merchant_placeholder))
                                    },
                                    trailingIcon = if (state.merchantText.isNotEmpty()) {
                                        {
                                            IconButton(onClick = actions::clearMerchant) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Clear,
                                                    contentDescription = stringResource(R.string.action_clear),
                                                )
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                )

                                if (state.blindMode) {
                                    Text(
                                        text = stringResource(R.string.quick_add_blind_mode_merchant_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // 标签与备注
                    CompactFieldButton(
                        label = stringResource(R.string.add_field_tags),
                        value = selectedTagSummary.ifEmpty { null },
                        placeholder = stringResource(R.string.add_placeholder_optional),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenTagPicker,
                    )
                    OutlinedTextField(
                        value = state.note,
                        onValueChange = actions::setNote,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.add_field_note)) },
                        placeholder = { Text(stringResource(R.string.add_placeholder_optional)) },
                    )
                }
            }

            state.error?.let { err ->
                Text(
                    text = err.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        Spacer(Modifier.height(LedgerSpacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
        ) {
            OutlinedButton(
                onClick = onDismissPayment,
                enabled = !state.isSaving,
                modifier = Modifier
                    .weight(1f)
                    .testTag(QuickAddTestTags.DISMISS),
            ) {
                Text(stringResource(R.string.quick_add_action_dismiss))
            }
            Button(
                onClick = onSave,
                enabled = !state.isSaving,
                modifier = Modifier
                    .weight(1.6f)
                    .testTag(QuickAddTestTags.SAVE),
            ) {
                Text(
                    stringResource(
                        if (state.isSaving) R.string.add_saving else R.string.quick_add_action_confirm,
                    ),
                )
            }
        }
    }
}

@Composable
private fun FlagBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    contentColor: Color,
    text: String,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 当前分类：预测出来的写“预测：餐饮 / 午餐”并附依据的类别，用户改选后只写分类名。 */
@Composable
private fun CategoryHeadline(state: QuickAddUiState, label: String?) {
    val isUnresolved = label == null && state.predictionReason == PredictionReason.UNRESOLVED
    val text = when {
        label != null && state.isCategoryPredicted -> stringResource(R.string.prediction_category, label)
        label != null -> label
        isUnresolved -> stringResource(R.string.prediction_none)
        else -> stringResource(R.string.add_choose_root_category)
    }
    Column {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = if (label != null) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        val reason = state.predictionReason?.takeIf { state.isCategoryPredicted }?.let(::reasonLabel)
        if (reason != null) {
            Text(
                text = stringResource(reason),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 预测依据只写类别，绝不出现具体的历史账单。 */
@StringRes
private fun reasonLabel(reason: PredictionReason): Int? = when (reason) {
    PredictionReason.MERCHANT_HISTORY_SECONDARY_CONFIRMED,
    PredictionReason.MERCHANT_HISTORY_PRIMARY_ONLY,
    PredictionReason.MERCHANT_LINK_PRIMARY_ONLY,
    -> R.string.prediction_reason_merchant
    PredictionReason.KEYWORD_DICTIONARY_PRIMARY,
    PredictionReason.KEYWORD_DICTIONARY_SECONDARY,
    -> R.string.prediction_reason_keyword
    PredictionReason.TIME_AMOUNT_HISTORY -> R.string.prediction_reason_amount_time
    PredictionReason.TIME_HISTORY -> R.string.prediction_reason_time
    PredictionReason.AMOUNT_HISTORY -> R.string.prediction_reason_amount
    PredictionReason.RECENT_FREQUENT -> R.string.prediction_reason_recent
    PredictionReason.REFUND_CATEGORY_FALLBACK -> R.string.prediction_reason_refund
    PredictionReason.TRANSFER_NO_CATEGORY, PredictionReason.UNRESOLVED -> null
}

@Composable
private fun CategoryChip(
    category: Category,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = category.name,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else insetColor(),
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CategoryBadge(
                name = category.name,
                type = category.type,
                visualKey = category.id,
                iconKey = category.iconKey,
                sizeDp = 24,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CompactFieldButton(
    label: String,
    value: String?,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = cardColor(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value ?: placeholder,
                style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
                fontWeight = if (value != null) FontWeight.Medium else FontWeight.Normal,
                color = if (value != null) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
