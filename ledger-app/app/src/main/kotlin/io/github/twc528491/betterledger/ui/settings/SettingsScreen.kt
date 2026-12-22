package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.ui.theme.LedgerPalettes
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.navigation.Routes
import io.github.twc528491.betterledger.ui.common.LedgerGroup
import io.github.twc528491.betterledger.ui.common.LedgerIconTile
import io.github.twc528491.betterledger.ui.common.LedgerListRow
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.util.AppLanguage
import io.github.twc528491.betterledger.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

/**
 * 设置总入口：记账项、外观与安全、数据管理均从这里进入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, navController: NavHostController) {
    val vm: SettingsViewModel = viewModel {
        SettingsViewModel(container.ledgerRepository, container.settings)
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val autoBookkeepingEnabled by container.sensingCoordinator.autoBookkeepingEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val autoUpdateCheckEnabled by container.settings.autoUpdateCheckEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val coroutineScope = rememberCoroutineScope()
    var showThemeDialog by remember { mutableStateOf(false) }
    var showPaletteDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val activity = context as? androidx.fragment.app.FragmentActivity
    // 语言切换会重建 Activity，这里读取一次即可。
    val language = remember { AppLanguage.current(context) }
    val hapticLight = rememberHapticLight()
    val hapticNavigation = rememberHapticNavigation()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.set_title)) },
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
                LedgerGroup(title = stringResource(R.string.set_group_bookkeeping)) {
                    LedgerListRow(
                        title = stringResource(R.string.set_bookkeeping_title),
                        subtitle = stringResource(R.string.set_bookkeeping_subtitle),
                        leading = { LedgerIconTile(Icons.AutoMirrored.Outlined.ReceiptLong) },
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.BOOKKEEPING_SETTINGS)
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_recurring_title),
                        subtitle = stringResource(R.string.set_recurring_entry_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.EventRepeat) },
                        showChevron = true,
                        onClick = {
                            navController.navigate(Routes.RECURRING_CHARGES)
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_auto_bookkeeping_title),
                        subtitle = stringResource(R.string.set_auto_bookkeeping_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.NotificationsActive) },
                        value = stringResource(
                            if (autoBookkeepingEnabled) R.string.set_auto_bookkeeping_live_on else R.string.set_auto_bookkeeping_live_off,
                        ),
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.AUTO_BOOKKEEPING)
                        },
                    )
                }
            }

            item {
                LedgerGroup(title = stringResource(R.string.set_group_data)) {
                    LedgerListRow(
                        title = stringResource(R.string.set_data_title),
                        subtitle = stringResource(R.string.set_data_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.Storage) },
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            navController.navigate(Routes.DATA)
                        },
                    )
                }
            }

            item {
                LedgerGroup(title = stringResource(R.string.set_group_app)) {
                    LedgerListRow(
                        title = stringResource(R.string.set_dark_mode),
                        leading = { LedgerIconTile(Icons.Outlined.DarkMode) },
                        value = themeLabel(state.themeMode),
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            showThemeDialog = true
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_color_palette),
                        leading = { LedgerIconTile(Icons.Outlined.Palette) },
                        value = paletteLabel(state.colorPalette),
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            showPaletteDialog = true
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.settings_language),
                        leading = { LedgerIconTile(Icons.Outlined.Language) },
                        value = languageLabel(language),
                        showChevron = true,
                        onClick = {
                            hapticNavigation()
                            showLanguageDialog = true
                        },
                    )
                    LedgerListRow(
                        title = stringResource(R.string.set_security_lock),
                        subtitle = stringResource(R.string.set_security_lock_subtitle),
                        leading = { LedgerIconTile(Icons.Outlined.Lock) },
                        trailing = {
                            Switch(
                                checked = state.securityLockEnabled,
                                onCheckedChange = { enabled ->
                                    hapticLight()
                                    if (enabled) {
                                        if (activity != null) {
                                            io.github.twc528491.betterledger.ui.security.promptForEnrollment(
                                                activity = activity,
                                                onSuccess = { vm.setSecurityLockEnabled(true) },
                                            )
                                        } else {
                                            vm.setSecurityLockEnabled(true)
                                        }
                                    } else {
                                        vm.setSecurityLockEnabled(false)
                                    }
                                },
                            )
                        },
                    )
                    if (container.updateRepository.isEnabled) {
                        LedgerListRow(
                            title = stringResource(R.string.set_update_check_title),
                            subtitle = stringResource(
                                R.string.set_update_check_subtitle,
                                io.github.twc528491.betterledger.BuildConfig.VERSION_NAME,
                            ),
                            leading = { LedgerIconTile(Icons.Outlined.SystemUpdate) },
                            showChevron = true,
                            onClick = {
                                hapticLight()
                                container.updateRepository.checkForUpdatesManual()
                            },
                        )
                        LedgerListRow(
                            title = stringResource(R.string.set_update_auto_title),
                            subtitle = stringResource(R.string.set_update_auto_subtitle),
                            leading = { LedgerIconTile(Icons.Outlined.Update) },
                            trailing = {
                                Switch(
                                    checked = autoUpdateCheckEnabled,
                                    onCheckedChange = { enabled ->
                                        hapticLight()
                                        coroutineScope.launch {
                                            container.settings.setAutoUpdateCheckEnabled(enabled)
                                        }
                                    },
                                )
                            },
                        )
                    }
                    LedgerListRow(
                        title = stringResource(R.string.set_about),
                        leading = { LedgerIconTile(Icons.Outlined.Info) },
                        value = stringResource(
                            R.string.set_about_version,
                            stringResource(R.string.app_name),
                            io.github.twc528491.betterledger.BuildConfig.VERSION_NAME,
                        ),
                    )
                }
            }
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column {
                    AppLanguage.Option.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    hapticLight()
                                    showLanguageDialog = false
                                    if (option != language && activity != null) {
                                        AppLanguage.apply(activity, option)
                                    }
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = language == option, onClick = null)
                            Text(languageLabel(option), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    Text(
                        stringResource(R.string.language_note),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }

    if (showPaletteDialog) {
        AlertDialog(
            onDismissRequest = { showPaletteDialog = false },
            title = { Text(stringResource(R.string.set_color_palette)) },
            text = {
                // 点选即时生效（对话框和背后的页面一起换色），便于对比；“完成”关闭。
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                ) {
                    LedgerPalettes.all.chunked(PALETTE_COLUMNS).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                            row.forEach { palette ->
                                PaletteSwatch(
                                    palette = palette,
                                    selected = state.colorPalette == palette,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        hapticLight()
                                        vm.setColorPalette(palette)
                                    },
                                )
                            }
                            repeat(PALETTE_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Text(
                        stringResource(R.string.set_color_palette_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = LedgerSpacing.xxs),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPaletteDialog = false }) { Text(stringResource(R.string.action_done)) }
            },
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text(stringResource(R.string.set_dark_mode)) },
            text = {
                Column {
                    listOf(
                        ThemeMode.SYSTEM,
                        ThemeMode.LIGHT,
                        ThemeMode.DARK,
                    ).forEach { mode ->
                        val label = themeLabel(mode)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    hapticLight()
                                    vm.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = state.themeMode == mode,
                                onClick = null,
                            )
                            Text(label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }

    UpdateDialogs(
        updateRepository = container.updateRepository,
        showManualFeedback = true,
    )
}

@Composable
private fun languageLabel(option: AppLanguage.Option): String = when (option) {
    AppLanguage.Option.SYSTEM -> stringResource(R.string.language_system)
    AppLanguage.Option.CHINESE -> stringResource(R.string.language_chinese)
    AppLanguage.Option.ENGLISH -> stringResource(R.string.language_english)
}

@Composable
private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.set_theme_system)
    ThemeMode.LIGHT -> stringResource(R.string.set_theme_light)
    ThemeMode.DARK -> stringResource(R.string.set_theme_dark)
}

private const val PALETTE_COLUMNS = 3

@Composable
private fun paletteLabel(palette: ColorPalette): String = stringResource(
    when (palette) {
        ColorPalette.PINE -> R.string.palette_pine
        ColorPalette.OCEAN -> R.string.palette_ocean
        ColorPalette.DUSK -> R.string.palette_dusk
        ColorPalette.ROSE -> R.string.palette_rose
        ColorPalette.CLAY -> R.string.palette_clay
        ColorPalette.GRAPHITE -> R.string.palette_graphite
    },
)

/**
 * 配色选项：迷你预览（页面背景 + 曲线 + 选中态 / 墨色主按钮）与名称。
 * 预览跟随当前深浅模式，选中项为主色粗描边 + 对勾。
 */
@Composable
private fun PaletteSwatch(
    palette: ColorPalette,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val dark = LocalLedgerDarkTheme.current
    val spec = LedgerPalettes.of(palette)
    val scheme = spec.scheme(dark)
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier = modifier
            .clip(shape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(scheme.background, MaterialTheme.shapes.small)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                val curve = Path().apply {
                    moveTo(0f, size.height * 0.9f)
                    cubicTo(size.width * 0.35f, size.height * 0.8f, size.width * 0.5f, size.height * 0.25f, size.width * 0.9f, size.height * 0.2f)
                }
                drawPath(curve, scheme.primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(scheme.primary, 3.dp.toPx(), Offset(size.width * 0.9f, size.height * 0.2f))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(10.dp)
                        .background(scheme.primaryContainer, CircleShape),
                )
                Box(
                    Modifier
                        .width(18.dp)
                        .height(10.dp)
                        .background(scheme.inverseSurface, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(
                paletteLabel(palette),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
