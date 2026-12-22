package io.github.twc528491.betterledger.navigation

import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.account.AccountDetailScreen
import io.github.twc528491.betterledger.ui.account.AccountsScreen
import io.github.twc528491.betterledger.ui.account.CalibrationListScreen
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberHapticStrong
import io.github.twc528491.betterledger.ui.home.HomeScreen
import io.github.twc528491.betterledger.ui.settings.AppearanceScreen
import io.github.twc528491.betterledger.ui.settings.AutoBookkeepingScreen
import io.github.twc528491.betterledger.ui.settings.BackupsScreen
import io.github.twc528491.betterledger.ui.settings.BookkeepingSettingsScreen
import io.github.twc528491.betterledger.ui.settings.BudgetsScreen
import io.github.twc528491.betterledger.ui.settings.CategoriesScreen
import io.github.twc528491.betterledger.ui.settings.DataScreen
import io.github.twc528491.betterledger.ui.settings.MerchantsScreen
import io.github.twc528491.betterledger.ui.settings.NotificationSamplesScreen
import io.github.twc528491.betterledger.ui.settings.RecurringChargesScreen
import io.github.twc528491.betterledger.ui.settings.SettingsScreen
import io.github.twc528491.betterledger.ui.settings.TagsScreen
import io.github.twc528491.betterledger.ui.statistics.StatisticsScreen
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import io.github.twc528491.betterledger.ui.theme.LocalUiStyle
import io.github.twc528491.betterledger.ui.theme.SystemBarIcons
import io.github.twc528491.betterledger.ui.transaction.AddTransactionScreen
import io.github.twc528491.betterledger.ui.transaction.PendingPaymentsScreen
import io.github.twc528491.betterledger.ui.transaction.RecycleBinScreen
import io.github.twc528491.betterledger.ui.transaction.TransactionsScreen

/** 带着已知内容打开记账页（校准余额时“补记一笔账单”）。[ledgerId] 为空时用当前账本。 */
data class AddPrefill(
    val type: TransactionType,
    val amount: Long,
    val accountId: String,
    val ledgerId: String? = null,
)

object Routes {
    const val HOME = "home"
    const val TRANSACTIONS = "transactions"
    const val STATISTICS = "statistics"
    const val ACCOUNTS = "accounts"
    const val SETTINGS = "settings"
    const val APPEARANCE = "appearance"
    const val BOOKKEEPING_SETTINGS = "bookkeeping_settings"
    const val ADD = "add?txId={txId}&type={type}&amount={amount}&accountId={accountId}&ledgerId={ledgerId}"
    const val RECYCLE = "recycle"
    const val CATEGORIES = "categories"
    const val BUDGETS = "budgets"
    const val DATA = "data"
    const val BACKUPS = "backups"
    const val MERCHANTS = "merchants"
    const val TAGS = "tags"
    const val RECURRING_CHARGES = "recurring_charges"
    const val AUTO_BOOKKEEPING = "auto_bookkeeping"
    const val NOTIFICATION_SAMPLES = "notification_samples"
    const val PENDING_PAYMENTS = "pending_payments"
    const val ACCOUNT_DETAIL = "account/{accountId}"
    const val CALIBRATION = "calibration"

    /** [ADD] 的可选参数：缺省时按新建空白账单处理。 */
    val ADD_ARGUMENTS = listOf("txId", "type", "amount", "accountId", "ledgerId").map {
        navArgument(it) { type = NavType.StringType; nullable = true; defaultValue = null }
    }

    fun add(txId: String? = null) = if (txId == null) "add?txId=" else "add?txId=$txId"
    fun add(prefill: AddPrefill) = "add?type=${prefill.type.name}&amount=${prefill.amount}" +
        "&accountId=${Uri.encode(prefill.accountId)}" +
        prefill.ledgerId?.let { "&ledgerId=${Uri.encode(it)}" }.orEmpty()

    fun addPrefill(arguments: Bundle?): AddPrefill? {
        val type = TransactionType.entries.firstOrNull { it.name == arguments?.getString("type") } ?: return null
        val amount = arguments?.getString("amount")?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        val accountId = arguments.getString("accountId") ?: return null
        return AddPrefill(type, amount, accountId, arguments.getString("ledgerId"))
    }

    fun accountDetail(accountId: String) = "account/$accountId"
}

/**
 * 根标签统一导航。首页优先直接回退到现有实例，避免从“最近交易 → 查看全部”
 * 进入账单页后，再点首页时被重复的已保存标签栈吞掉。
 */
fun androidx.navigation.NavHostController.navigateToRootTab(route: String) {
    if (route == Routes.HOME && popBackStack(Routes.HOME, inclusive = false)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun LedgerApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTabRoute = currentRoute in tabRoutes
    val hapticNavigation = rememberHapticNavigation()
    val hapticStrong = rememberHapticStrong()

    // 首次启动：创建默认账本 + 默认分类；恢复后当前账本失效时回退到第一个有效账本。
    LaunchedEffect(Unit) {
        container.ledgerRepository.ensureDefaultLedger()
        container.ledgerRepository.fallbackCurrentLedgerIfInvalid()
    }

    // “面”风格的首页，状态栏后面是大块主题色。
    SystemBarIcons(
        statusBarOnDark = LocalLedgerDarkTheme.current || LocalUiStyle.current == UiStyle.PLANE && currentRoute == Routes.HOME,
    )

    // 各页自己处理状态栏与底部手势区；四个主页面的内容从悬浮导航下面穿过。
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        NavHost(navController = navController, startDestination = Routes.HOME) {
            composable(Routes.HOME) { HomeScreen(container, navController) }
            composable(Routes.TRANSACTIONS) { TransactionsScreen(container, navController) }
            composable(Routes.STATISTICS) { StatisticsScreen(container, navController) }
            composable(Routes.ACCOUNTS) { AccountsScreen(container, navController) }
            composable(Routes.SETTINGS) { SettingsScreen(container, navController) }
            composable(Routes.APPEARANCE) { AppearanceScreen(container, navController) }
            composable(Routes.RECURRING_CHARGES) { RecurringChargesScreen(container, navController) }
            composable(Routes.AUTO_BOOKKEEPING) { AutoBookkeepingScreen(container, navController) }
            composable(Routes.NOTIFICATION_SAMPLES) { NotificationSamplesScreen(container, navController) }
            composable(Routes.PENDING_PAYMENTS) { PendingPaymentsScreen(container, navController) }
            composable(Routes.BOOKKEEPING_SETTINGS) { BookkeepingSettingsScreen(container, navController) }
            composable(Routes.ADD, arguments = Routes.ADD_ARGUMENTS) { entry ->
                val txId = entry.arguments?.getString("txId")?.ifEmpty { null }
                val prefill = remember(entry) { Routes.addPrefill(entry.arguments) }
                AddTransactionScreen(container, navController, txId, prefill)
            }
            composable(Routes.RECYCLE) { RecycleBinScreen(container, navController) }
            composable(Routes.CATEGORIES) { CategoriesScreen(container, navController) }
            composable(Routes.BUDGETS) { BudgetsScreen(container, navController) }
            composable(Routes.DATA) { DataScreen(container, navController) }
            composable(Routes.BACKUPS) { BackupsScreen(container, navController) }
            composable(Routes.MERCHANTS) { MerchantsScreen(container, navController) }
            composable(Routes.TAGS) { TagsScreen(container, navController) }
            composable(Routes.CALIBRATION) { CalibrationListScreen(container, navController) }
            composable(Routes.ACCOUNT_DETAIL) { entry ->
                val id = entry.arguments?.getString("accountId").orEmpty()
                AccountDetailScreen(container, navController, id)
            }
        }
        if (isTabRoute) {
            FloatingNavigation(
                currentRoute = currentRoute,
                onSelect = { route ->
                    hapticNavigation()
                    navController.navigateToRootTab(route)
                },
                onAdd = {
                    hapticStrong()
                    navController.navigate(Routes.add())
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
