package io.github.twc528491.betterledger.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.BuildConfig
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.sensing.SensingPermissions
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.LedgerGroupLabel
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageRow
import io.github.twc528491.betterledger.ui.common.PageSwitchRow
import io.github.twc528491.betterledger.ui.common.overspendColor
import io.github.twc528491.betterledger.ui.common.recentTimeText
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.common.wholeAmountText
import io.github.twc528491.betterledger.ui.security.promptForEnrollment
import io.github.twc528491.betterledger.ui.transaction.EntryPickerOption
import io.github.twc528491.betterledger.ui.transaction.EntryPickerSheet
import io.github.twc528491.betterledger.util.AppLanguage
import io.github.twc528491.betterledger.viewmodel.SettingsOverviewViewModel
import io.github.twc528491.betterledger.viewmodel.SettingsViewModel

/** 设置：记账、自动、数据与应用三组；右侧写当前的值，没读到时留空。 */
@Composable
fun SettingsScreen(container: AppContainer, navController: NavHostController) {
    val vm: SettingsViewModel = viewModel { SettingsViewModel(container.settings) }
    val overviewVm: SettingsOverviewViewModel = viewModel {
        SettingsOverviewViewModel(
            container.ledgerRepository, container.budgetRepository, container.recurringChargeRepository, container.settings,
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val overview by overviewVm.overview.collectAsStateWithLifecycle()
    val undo = rememberUndoRunner()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    // 语言切换会重建 Activity，这里读取一次即可。
    val language = remember { AppLanguage.current(context) }
    var pickingLanguage by remember { mutableStateOf(false) }
    val attention = MaterialTheme.colorScheme.onSurfaceVariant to overspendColor()
    val open = { route: String -> { navController.navigate(route) } }

    LedgerSubPage(
        title = stringResource(R.string.set_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
    ) {
        item(key = "bookkeeping") {
            LedgerGroupLabel(stringResource(R.string.set_group_bookkeeping))
            SettingsRow(LedgerIcons.Book, R.string.set_ledgers_title, overview?.ledgerName, onClick = open(Routes.LEDGERS))
            SettingsRow(LedgerIcons.Categories, R.string.set_categories_title, onClick = open(Routes.CATEGORIES))
            SettingsRow(LedgerIcons.Merchant, R.string.set_merchants_title, onClick = open(Routes.MERCHANTS))
            SettingsRow(LedgerIcons.Tag, R.string.set_tags_title, onClick = open(Routes.TAGS))
            SettingsRow(
                LedgerIcons.Budget,
                R.string.set_budgets_title,
                overview?.let { o ->
                    o.monthlyBudget?.let { stringResource(R.string.set_budget_per_month, wholeAmountText(it)) }
                        ?: stringResource(R.string.set_budget_not_set)
                },
                onClick = open(Routes.BUDGETS),
            )
            GroupDivider()
        }
        item(key = "automatic") {
            LedgerGroupLabel(stringResource(R.string.set_group_automatic))
            val auto = rememberAutoBookkeepingStatus(container)
            SettingsRow(
                LedgerIcons.Bolt,
                R.string.set_auto_bookkeeping_title,
                auto?.let { stringResource(it.label) },
                valueColor = if (auto == AutoBookkeepingStatus.NEEDS_ATTENTION) attention.second else attention.first,
                onClick = open(Routes.AUTO_BOOKKEEPING),
            )
            val failed = overview?.failedCharges ?: 0
            val active = overview?.activeCharges ?: 0
            SettingsRow(
                LedgerIcons.Repeat,
                R.string.set_recurring_title,
                when {
                    failed > 0 -> pluralStringResource(R.plurals.set_recurring_failed_count, failed, failed)
                    active > 0 -> pluralStringResource(R.plurals.set_recurring_active_count, active, active)
                    else -> null
                },
                valueColor = if (failed > 0) attention.second else attention.first,
                onClick = open(Routes.RECURRING_CHARGES),
            )
            GroupDivider()
        }
        item(key = "app") {
            LedgerGroupLabel(stringResource(R.string.set_group_data_app))
            PageRow(
                title = stringResource(R.string.set_backups_title),
                icon = LedgerIcons.Backup,
                subtitle = overview?.backupWarning,
                subtitleColor = MaterialTheme.colorScheme.error,
                subtitleMaxLines = 2,
                value = overview?.let { o -> o.lastBackupAt?.let { recentTimeText(it) } ?: stringResource(R.string.set_backup_never) },
                chevron = true,
                onClick = open(Routes.BACKUPS),
            )
            SettingsRow(LedgerIcons.Palette, R.string.set_appearance, paletteLabel(state.colorPalette), onClick = open(Routes.APPEARANCE))
            SettingsRow(LedgerIcons.Globe, R.string.settings_language, languageLabel(language)) { pickingLanguage = true }
            PageSwitchRow(
                title = stringResource(R.string.set_security_lock),
                icon = LedgerIcons.Lock,
                checked = state.securityLockEnabled,
                onCheckedChange = { enabled ->
                    if (enabled && activity != null) {
                        promptForEnrollment(
                            activity = activity,
                            onSuccess = { vm.setSecurityLockEnabled(true) },
                            onUnavailable = { undo.show(context.getString(R.string.set_security_lock_unavailable)) },
                        )
                    } else {
                        vm.setSecurityLockEnabled(enabled)
                    }
                },
            )
            SettingsRow(LedgerIcons.Info, R.string.set_about, BuildConfig.VERSION_NAME, onClick = open(Routes.ABOUT))
        }
    }

    if (pickingLanguage) {
        EntryPickerSheet(
            title = stringResource(R.string.settings_language),
            subtitle = stringResource(R.string.language_note),
            options = AppLanguage.Option.entries.map { EntryPickerOption(it.name, languageLabel(it), selected = it == language) },
            onPick = { picked ->
                pickingLanguage = false
                val option = AppLanguage.Option.valueOf(picked)
                if (option != language && activity != null) AppLanguage.apply(activity, option)
            },
            onDismiss = { pickingLanguage = false },
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    @StringRes title: Int,
    value: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) = PageRow(title = stringResource(title), icon = icon, value = value, valueColor = valueColor, chevron = true, onClick = onClick)

/** 设置页上自动记账一行的状态。 */
internal enum class AutoBookkeepingStatus(@StringRes val label: Int) {
    OFF(R.string.set_status_off),
    ON(R.string.set_status_on),
    NEEDS_ATTENTION(R.string.set_status_attention),
}

/** 没读到开关之前为 null；从系统设置回来时重新检查权限。 */
@Composable
private fun rememberAutoBookkeepingStatus(container: AppContainer): AutoBookkeepingStatus? {
    val coordinator = container.sensingCoordinator
    val enabled by coordinator.autoBookkeepingEnabled.collectAsStateWithLifecycle(initialValue = null)
    val capsule by coordinator.paymentCapsuleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val diagnostics by coordinator.diagnostics.snapshot.collectAsStateWithLifecycle()
    var permissions by remember { mutableStateOf(coordinator.checkPermissionStatus()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissions = coordinator.checkPermissionStatus() }
    return when (enabled) {
        null -> null
        false -> AutoBookkeepingStatus.OFF
        true -> {
            val ready = SensingPermissions.setupIssues(permissions, diagnostics.isConnected).isEmpty() &&
                (!capsule || permissions.canDrawOverlays)
            if (ready) AutoBookkeepingStatus.ON else AutoBookkeepingStatus.NEEDS_ATTENTION
        }
    }
}

@Composable
private fun languageLabel(option: AppLanguage.Option): String = when (option) {
    AppLanguage.Option.SYSTEM -> stringResource(R.string.language_system)
    AppLanguage.Option.CHINESE -> stringResource(R.string.language_chinese)
    AppLanguage.Option.ENGLISH -> stringResource(R.string.language_english)
}
