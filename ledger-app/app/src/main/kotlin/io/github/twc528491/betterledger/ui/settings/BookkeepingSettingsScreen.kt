package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.LedgerGroup
import io.github.twc528491.betterledger.ui.common.LedgerIconTile
import io.github.twc528491.betterledger.ui.common.LedgerListRow
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.viewmodel.SettingsViewModel

/**
 * 记账设置（放在首页右上角明显位置）：
 * 分类 / 商家 / 标签 / 预算 / 账本管理——与记账直接相关的配置。
 * 深色模式、安全锁、数据管理等综合设置见 [SettingsScreen]（资产页角落入口）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookkeepingSettingsScreen(container: AppContainer, navController: NavHostController) {
    val vm: SettingsViewModel = viewModel {
        SettingsViewModel(container.ledgerRepository, container.settings)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val hapticNavigation = rememberHapticNavigation()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.set_bookkeeping_title)) },
                navigationIcon = {
                    IconButton(onClick = {
                        hapticNavigation()
                        navController.popBackStack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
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
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.lg),
        ) {
            item {
                LedgerGroup(title = stringResource(R.string.set_group_items)) {
                    SettingsRow(
                        Icons.Outlined.Category,
                        stringResource(R.string.set_categories_title),
                        stringResource(R.string.set_categories_subtitle),
                    ) {
                        hapticNavigation()
                        navController.navigate(Routes.CATEGORIES)
                    }
                    SettingsRow(
                        Icons.Outlined.Storefront,
                        stringResource(R.string.set_merchants_title),
                        stringResource(R.string.set_merchants_subtitle),
                    ) {
                        hapticNavigation()
                        navController.navigate(Routes.MERCHANTS)
                    }
                    SettingsRow(
                        Icons.Outlined.Sell,
                        stringResource(R.string.set_tags_title),
                        stringResource(R.string.set_tags_subtitle),
                    ) {
                        hapticNavigation()
                        navController.navigate(Routes.TAGS)
                    }
                    SettingsRow(
                        Icons.Outlined.Savings,
                        stringResource(R.string.set_budgets_title),
                        stringResource(R.string.set_budgets_subtitle),
                    ) {
                        hapticNavigation()
                        navController.navigate(Routes.BUDGETS)
                    }
                }
            }

            item {
                LedgerGroup(title = stringResource(R.string.set_group_ledger)) {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                        title = stringResource(R.string.set_ledgers_title),
                        subtitle = stringResource(R.string.set_ledger_current, state.currentLedgerName),
                    ) {
                        hapticNavigation()
                        navController.navigate(Routes.LEDGERS)
                    }
                }
            }
        }
    }
}

/** 设置入口行：浅色图标方块 + 标题 / 说明 + 箭头。 */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    onClick: () -> Unit,
) {
    LedgerListRow(
        title = title,
        subtitle = subtitle,
        leading = { LedgerIconTile(icon) },
        showChevron = true,
        onClick = onClick,
    )
}
