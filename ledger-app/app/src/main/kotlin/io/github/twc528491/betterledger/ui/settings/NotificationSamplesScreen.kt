package io.github.twc528491.betterledger.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.twc528491.betterledger.BuildConfig
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.runRepo
import io.github.twc528491.betterledger.sensing.CapturedNotificationSample
import io.github.twc528491.betterledger.ui.common.EmptyState
import io.github.twc528491.betterledger.ui.common.FieldError
import io.github.twc528491.betterledger.ui.common.GroupDivider
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.LedgerSubPage
import io.github.twc528491.betterledger.ui.common.PageSwitchRow
import io.github.twc528491.betterledger.ui.common.PageTextAction
import io.github.twc528491.betterledger.ui.common.PairedButtons
import io.github.twc528491.betterledger.ui.common.PrimaryButton
import io.github.twc528491.betterledger.ui.common.SecondaryButton
import io.github.twc528491.betterledger.ui.common.SheetDragHandle
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.recentTimeText
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.theme.PageMargin
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ExportFileStamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")

/** 通知样本：排查用。最上面是收集开关，下面勾选样本，底部删除或预览导出。样本保存时已经脱敏。 */
@Composable
fun NotificationSamplesScreen(container: AppContainer, navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = rememberUndoRunner()
    val collector = container.sampleCollector
    val coordinator = container.sensingCoordinator
    val collecting by coordinator.notificationSamplingEnabled.collectAsStateWithLifecycle(initialValue = null)
    val samples by collector.samples.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var deleting by remember { mutableStateOf(false) }
    // 只记所选的 ID：内容可能很长，放不进保存的界面状态。
    var exportIds by rememberSaveable { mutableStateOf<List<String>?>(null) }

    // 进入页面时清理过期样本并刷新列表。
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { collector.listSamples() } }
    LaunchedEffect(samples) { selected = selected.intersect(samples.mapTo(HashSet()) { it.id }) }
    val allSelected = samples.isNotEmpty() && selected.size == samples.size

    LedgerSubPage(
        title = stringResource(R.string.set_samples_title),
        onBack = { navController.popBackStack() },
        snackbar = undo.snackbar,
        ready = collecting != null,
        actions = {
            if (samples.isNotEmpty()) {
                PageTextAction(stringResource(if (allSelected) R.string.action_deselect_all else R.string.action_select_all)) {
                    selected = if (allSelected) emptySet() else samples.mapTo(HashSet()) { it.id }
                }
            }
        },
        bottomBar = if (samples.isEmpty()) null else {
            {
                PairedButtons(
                    Modifier.padding(horizontal = PageMargin, vertical = 10.dp),
                    secondary = {
                        SecondaryButton(
                            stringResource(R.string.action_delete), { deleting = true }, Modifier.fillMaxWidth(),
                            enabled = selected.isNotEmpty(), danger = true,
                        )
                    },
                    primary = {
                        PrimaryButton(
                            if (selected.isEmpty()) stringResource(R.string.set_samples_export)
                            else stringResource(R.string.set_samples_export_count, selected.size),
                            { exportIds = selected.toList() }, Modifier.fillMaxWidth(), enabled = selected.isNotEmpty(),
                        )
                    },
                )
            }
        },
    ) {
        item(key = "collect") {
            PageSwitchRow(
                stringResource(R.string.set_samples_collect),
                checked = collecting == true,
                subtitle = stringResource(R.string.set_samples_collect_text),
                onCheckedChange = { on -> scope.launch { coordinator.setNotificationSamplingEnabled(on) } },
            )
            GroupDivider()
        }
        if (samples.isEmpty()) item(key = "empty") {
            EmptyState(
                icon = LedgerIcons.Document,
                title = stringResource(R.string.set_samples_empty_title),
                subtitle = stringResource(R.string.set_samples_empty_subtitle),
            )
        }
        items(samples, key = { it.id }) { sample ->
            SampleRow(sample, sample.id in selected) { checked ->
                selected = if (checked) selected + sample.id else selected - sample.id
            }
        }
    }

    if (deleting) {
        val ids = selected
        DeleteDialog(
            title = if (allSelected) stringResource(R.string.set_samples_clear_title, ids.size)
            else pluralStringResource(R.plurals.set_samples_delete_title, ids.size, ids.size),
            text = stringResource(R.string.set_samples_delete_text),
            onDismiss = { deleting = false },
            delete = {
                runRepo {
                    withContext(Dispatchers.IO) { collector.deleteByIds(ids) }
                }.onSuccess { undo.show(context.resources.getQuantityString(R.plurals.set_samples_deleted, it, it)) }
            },
            onDeleted = {
                deleting = false
                selected = emptySet()
            },
        )
    }

    exportIds?.let { ids ->
        ExportSheet(
            count = ids.size,
            load = { withContext(Dispatchers.IO) { collector.exportSanitizedJson(ids.toSet(), BuildConfig.VERSION_NAME) } },
            onDismiss = { exportIds = null },
            onDone = {
                exportIds = null
                undo.show(it)
            },
        )
    }
}

/** 导出预览。保存时等系统返回结果、写完文件后才关闭；进程被回收过就按所选样本重新生成，不会存出空文件。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSheet(count: Int, load: suspend () -> String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentLoad by rememberUpdatedState(load)
    val json by produceState<String?>(null) { value = currentLoad() }
    var error by remember { mutableStateOf<String?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = json ?: currentLoad()
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                }.isSuccess
            }
            if (saved) onDone(context.getString(R.string.set_samples_saved_done))
            else error = context.getString(R.string.set_samples_saved_failed)
        }
    }
    // 读到内容再打开：打开过程中内容变高，面板不会跟着重新定位，按钮会留在屏幕外。
    val content = json ?: return
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = { SheetDragHandle() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            Text(
                pluralStringResource(R.plurals.set_samples_preview_title, count, count),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            )
            Text(
                stringResource(R.string.set_samples_preview_note),
                Modifier.padding(top = 4.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 280.dp)
                    .background(fillColor(), RoundedCornerShape(14.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                Text(content, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            }
            FieldError(error)
            PairedButtons(
                Modifier.padding(top = 14.dp),
                secondary = {
                    SecondaryButton(
                        stringResource(R.string.set_samples_action_copy),
                        {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("sanitized_samples", content))
                            onDone(context.getString(R.string.set_samples_copied))
                        },
                        Modifier.fillMaxWidth(),
                    )
                },
                primary = {
                    SecondaryButton(
                        stringResource(R.string.set_samples_action_share),
                        {
                            val share = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.set_samples_share_subject))
                                .putExtra(Intent.EXTRA_TEXT, content)
                            runCatching { context.startActivity(Intent.createChooser(share, null)) }
                                .onFailure { error = context.getString(R.string.set_samples_share_failed) }
                        },
                        Modifier.fillMaxWidth(),
                    )
                },
            )
            PrimaryButton(
                stringResource(R.string.set_samples_action_save),
                {
                    error = null
                    val stamp = Instant.now().atZone(ZoneId.systemDefault()).format(ExportFileStamp)
                    runCatching { saveLauncher.launch("better-ledger-samples-$stamp.json") }
                        .onFailure { error = context.getString(R.string.set_samples_saved_failed) }
                },
                Modifier.padding(top = 10.dp).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SampleRow(sample: CapturedNotificationSample, checked: Boolean, onToggle: (Boolean) -> Unit) {
    val body = remember(sample) {
        val text = sample.text?.trim().orEmpty()
        val big = sample.bigText?.trim().orEmpty()
        when {
            text.isEmpty() || big.contains(text) -> big
            big.isEmpty() -> text
            else -> "$text\n$big"
        }
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Checkbox, onValueChange = onToggle)
            .padding(horizontal = PageMargin, vertical = 10.dp),
    ) {
        Checkbox(checked, onCheckedChange = null, modifier = Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                sample.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.set_samples_no_title),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (body.isNotEmpty()) Text(body, style = MaterialTheme.typography.bodyMedium, color = muted)
            Text(
                stringResource(sourceCategoryLabel(sample.sourceCategory)) + " · " + recentTimeText(sample.capturedAt),
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
            Text(sample.packageName, style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}
