package io.github.twc528491.betterledger.ui.settings

import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.LedgerButton
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.BuildConfig
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.sensing.NotificationSourceCategory
import io.github.twc528491.betterledger.sensing.CapturedNotificationSample
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.LedgerCard
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.rememberHapticConfirm
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.common.rememberHapticNavigation
import io.github.twc528491.betterledger.ui.common.rememberHapticReject
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val sampleTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

private val exportFileNameFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")

/**
 * 本机通知采样样本管理页：
 * - 展示 7 天 / 200 条自动清理策略与默认脱敏说明；
 * - 支持逐条勾选、全选/取消全选、删除单条与一键清空；
 * - 导出前展示脱敏 JSON 预览，支持保存为文件（SAF）、系统分享与复制到剪贴板。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSamplesScreen(container: AppContainer, navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticLight = rememberHapticLight()
    val hapticNavigation = rememberHapticNavigation()
    val hapticConfirm = rememberHapticConfirm()
    val hapticReject = rememberHapticReject()

    val samples by container.sampleCollector.samples.collectAsStateWithLifecycle()
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var previewJson by remember { mutableStateOf<String?>(null) }
    var previewCount by remember { mutableStateOf(0) }

    // 进入页面时触发一次 7 天/200 条过期清理并刷新列表。
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            container.sampleCollector.listSamples()
        }
    }

    // 列表变化时清理已失效的勾选 ID。
    LaunchedEffect(samples) {
        val validIds = samples.map { it.id }.toSet()
        if (selectedIds.any { it !in validIds }) {
            selectedIds = selectedIds.intersect(validIds)
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val content = previewJson ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            if (saved) hapticConfirm() else hapticReject()
            snackbarHostState.showSnackbar(
                context.getString(
                    if (saved) R.string.set_samples_saved_done else R.string.set_samples_saved_failed,
                ),
            )
        }
    }

    val allSelected = samples.isNotEmpty() && selectedIds.size == samples.size

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.set_samples_title)) },
                navigationIcon = {
                    IconButton(onClick = {
                        hapticNavigation()
                        navController.popBackStack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (samples.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                hapticLight()
                                selectedIds = if (allSelected) {
                                    emptySet()
                                } else {
                                    samples.map { it.id }.toSet()
                                }
                            },
                        ) {
                            Text(
                                stringResource(
                                    if (allSelected) R.string.set_samples_deselect_all else R.string.set_samples_select_all,
                                ),
                            )
                        }
                        IconButton(onClick = {
                            hapticLight()
                            showClearConfirm = true
                        }) {
                            Icon(
                                Icons.Outlined.DeleteSweep,
                                contentDescription = stringResource(R.string.set_samples_clear_all),
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (samples.isNotEmpty()) {
                Surface(
                    color = cardColor(),
                    tonalElevation = 0.dp,
                ) {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = LedgerSpacing.md, vertical = LedgerSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.set_samples_selected_count, selectedIds.size),
                                style = LedgerNumerals.of(MaterialTheme.typography.bodyMedium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LedgerButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = {
                                    hapticLight()
                                    val ids = selectedIds
                                    scope.launch {
                                        val exported = withContext(Dispatchers.IO) {
                                            container.sampleCollector.exportSanitizedJson(
                                                selectedIds = ids,
                                                appVersion = BuildConfig.VERSION_NAME,
                                            )
                                        }
                                        previewCount = ids.size
                                        previewJson = exported
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.set_samples_preview_export))
                            }
                        }
                    }
                }
            }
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
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
        ) {
            item {
                LedgerCard(containerColor = fillColor()) {
                    Text(
                        text = stringResource(R.string.set_samples_policy_banner, samples.size),
                        style = LedgerNumerals.of(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (samples.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Description,
                        title = stringResource(R.string.set_samples_empty_title),
                        subtitle = stringResource(R.string.set_samples_empty_subtitle),
                    )
                }
            } else {
                items(items = samples, key = { it.id }) { sample ->
                    val checked = sample.id in selectedIds
                    SampleItemCard(
                        sample = sample,
                        checked = checked,
                        onToggle = {
                            hapticLight()
                            selectedIds = if (checked) selectedIds - sample.id else selectedIds + sample.id
                        },
                        onDelete = {
                            hapticLight()
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    container.sampleCollector.deleteById(sample.id)
                                }
                                selectedIds = selectedIds - sample.id
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.set_samples_deleted),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.set_samples_clear_confirm_title)) },
            text = {
                Text(stringResource(R.string.set_samples_clear_confirm_message, samples.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        hapticConfirm()
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                container.sampleCollector.clearAll()
                            }
                            selectedIds = emptySet()
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.set_samples_cleared),
                            )
                        }
                    },
                ) {
                    Text(
                        stringResource(R.string.set_samples_clear_all),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val currentPreview = previewJson
    if (currentPreview != null) {
        AlertDialog(
            onDismissRequest = { previewJson = null },
            title = { Text(stringResource(R.string.set_samples_preview_title, previewCount)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
                    Text(
                        text = stringResource(R.string.set_samples_preview_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        color = fillColor(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 320.dp),
                    ) {
                        Text(
                            text = currentPreview,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(LedgerSpacing.sm),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                    ) {
                        TextButton(
                            onClick = {
                                hapticLight()
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("sanitized_samples", currentPreview),
                                )
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.set_samples_copied),
                                    )
                                }
                            },
                        ) {
                            Text(stringResource(R.string.set_samples_action_copy))
                        }
                        TextButton(
                            onClick = {
                                hapticLight()
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        context.getString(R.string.set_samples_share_subject),
                                    )
                                    putExtra(Intent.EXTRA_TEXT, currentPreview)
                                }
                                val launched = runCatching {
                                    context.startActivity(
                                        Intent.createChooser(
                                            shareIntent,
                                            context.getString(R.string.set_samples_action_share),
                                        ),
                                    )
                                    true
                                }.getOrDefault(false)
                                if (!launched) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.set_samples_share_failed),
                                        )
                                    }
                                }
                            },
                        ) {
                            Text(stringResource(R.string.set_samples_action_share))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        hapticLight()
                        val stamp = Instant.now()
                            .atZone(ZoneId.systemDefault())
                            .format(exportFileNameFormatter)
                        saveJsonLauncher.launch("better-ledger-samples-$stamp.json")
                    },
                ) {
                    Text(stringResource(R.string.set_samples_action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { previewJson = null }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

@Composable
private fun SampleItemCard(
    sample: CapturedNotificationSample,
    checked: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val formattedTime = remember(sample.capturedAt) {
        Instant.ofEpochMilli(sample.capturedAt)
            .atZone(ZoneId.systemDefault())
            .format(sampleTimeFormatter)
    }
    val bodyText = remember(sample.text, sample.bigText) {
        val t = sample.text?.trim().orEmpty()
        val bt = sample.bigText?.trim().orEmpty()
        when {
            bt.isEmpty() -> t
            t.isEmpty() -> bt
            bt.contains(t) -> bt
            else -> "$t\n$bt"
        }
    }

    LedgerCard(
        modifier = Modifier.clickable(onClick = onToggle),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Spacer(Modifier.width(LedgerSpacing.xxs))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                ) {
                    Text(
                        text = categoryLabel(sample.sourceCategory),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Text(
                        text = formattedTime,
                        style = LedgerNumerals.of(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = sample.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.set_samples_delete_item),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = sample.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.set_samples_no_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (bodyText.isNotEmpty()) {
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun categoryLabel(category: NotificationSourceCategory): String = stringResource(
    when (category) {
        NotificationSourceCategory.WECHAT -> R.string.set_samples_category_wechat
        NotificationSourceCategory.ALIPAY -> R.string.set_samples_category_alipay
        NotificationSourceCategory.UNIONPAY -> R.string.set_samples_category_unionpay
        NotificationSourceCategory.BANK -> R.string.set_samples_category_bank
        NotificationSourceCategory.SMS -> R.string.set_samples_category_sms
    },
)
