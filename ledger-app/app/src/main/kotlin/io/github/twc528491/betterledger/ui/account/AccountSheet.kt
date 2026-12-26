package io.github.twc528491.betterledger.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.calc.InterestEstimate
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.ui.common.AccountVisuals
import io.github.twc528491.betterledger.ui.common.AmountDraft
import io.github.twc528491.betterledger.ui.common.ChipIconSpace
import io.github.twc528491.betterledger.ui.common.ChoiceChip
import io.github.twc528491.betterledger.ui.common.EditSheet
import io.github.twc528491.betterledger.ui.common.EditSheetState
import io.github.twc528491.betterledger.ui.common.SheetFieldDivider
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.SheetLabel
import io.github.twc528491.betterledger.ui.common.SheetPickerRow
import io.github.twc528491.betterledger.ui.common.SheetSwitchRow
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.common.accountTypeLabel
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.transaction.DateWheelSheet
import io.github.twc528491.betterledger.util.DateLabels
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UserFacingException
import io.github.twc528491.betterledger.util.userMessage
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlinx.coroutines.launch

/** 账户面板填好的内容。[startTime] 为 null 表示没改过起始日期。 */
internal data class AccountForm(
    val name: String,
    val type: AccountType,
    val initialBalance: Long,
    val startTime: Long?,
    val isInterestBearing: Boolean,
    val annualRateBps: Int?,
)

/** 新建账户选的起始日期：今天就从现在算起，其他日期从那天 0 点算起。 */
internal fun newAccountStart(picked: LocalDate?, now: ZonedDateTime): Long =
    (if (picked == null || picked == now.toLocalDate()) now else picked.atStartOfDay(now.zone)).toInstant().toEpochMilli()

private enum class AccountField { NAME, START, RATE }

/** 保存被拒绝时，原因写在哪个字段下面。 */
private fun fieldOf(error: Throwable): AccountField = when ((error as? UserFacingException)?.messageRes) {
    R.string.err_initial_time_after_transactions, R.string.err_initial_time_after_checkpoint -> AccountField.START
    R.string.err_annual_rate_invalid -> AccountField.RATE
    else -> AccountField.NAME
}

/** 新建和编辑账户共用：名称、类型、初始余额、起始日期、会产生利息；编辑时右上角归档，下面可以合并。 */
@Composable
internal fun AccountSheet(
    account: Account?,
    currency: String,
    /** 当前账本的本位币：只有外币才写币种。 */
    base: String?,
    save: suspend (AccountForm) -> Result<*>,
    onDismiss: () -> Unit,
    isCalibrated: Boolean = false,
    state: EditSheetState = rememberEditSheetState(),
    onArchive: ((onFailed: (String) -> Unit) -> Unit)? = null,
    onMerge: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val original = remember { account }
    val firstBalance = remember {
        original?.let { BalanceInput(it.initialBalance < 0, AmountDraft.of(abs(it.initialBalance)).ifEmpty { "0" }) } ?: BalanceInput()
    }
    val firstRate = remember { original?.annualRateBps?.let(InterestEstimate::formatPercent).orEmpty() }
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var type by remember { mutableStateOf(original?.type ?: AccountType.CASH) }
    var balance by remember { mutableStateOf(firstBalance) }
    var pickedTime by remember { mutableStateOf<Long?>(null) }
    var interest by remember { mutableStateOf(original?.isInterestBearing ?: false) }
    var rate by remember { mutableStateOf(firstRate) }
    var error by remember { mutableStateOf<Pair<AccountField, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    val errorAt = { field: AccountField -> error?.takeIf { it.first == field }?.second }
    val startTime = pickedTime ?: original?.initialBalanceTime ?: TimeUtils.now()

    EditSheet(
        title = stringResource(if (original == null) R.string.account_new else R.string.account_edit),
        dirty = name.trim() != original?.name.orEmpty().trim() || type != (original?.type ?: AccountType.CASH) || balance != firstBalance ||
            pickedTime != null || interest != (original?.isInterestBearing ?: false) || (interest && rate != firstRate),
        busy = busy,
        canSave = name.isNotBlank(),
        saveLabel = stringResource(if (original == null) R.string.action_create else R.string.action_save),
        state = state,
        onDismiss = onDismiss,
        action = onArchive?.let { archive ->
            SheetHeaderAction(stringResource(R.string.action_archive), danger = false) { archive { error = AccountField.NAME to it } }
        },
        onSave = {
            val bps = rate.trim().takeIf { interest && it.isNotEmpty() }?.let { InterestEstimate.parsePercent(it) ?: -1 }
            if (bps == -1) {
                error = AccountField.RATE to context.getString(R.string.err_annual_rate_invalid)
            } else {
                busy = true
                error = null
                scope.launch {
                    save(AccountForm(name.trim(), type, balance.minor ?: 0L, pickedTime, interest, bps))
                        .onSuccess { state.close() }
                        .onFailure {
                            error = fieldOf(it) to it.userMessage(context, R.string.set_save_failed)
                            busy = false
                        }
                }
            }
        },
    ) {
        SheetTextField(
            label = stringResource(R.string.field_name),
            value = name,
            onValueChange = {
                name = it
                error = null
            },
            error = errorAt(AccountField.NAME),
            autoFocus = original == null,
            enabled = !busy,
        )
        SheetLabel(stringResource(R.string.account_type))
        AccountTypeGrid(type) { type = it }
        SheetLabel(stringResource(R.string.account_opening_balance))
        BalanceField(
            input = balance,
            onChange = { balance = it },
            currency = currency,
            base = base,
            description = stringResource(R.string.account_opening_balance),
            modifier = Modifier.fillMaxWidth().balanceFieldBackground(),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (isCalibrated) FieldNote(stringResource(R.string.account_opening_calibrated_note))
        Spacer(Modifier.height(6.dp))
        SheetPickerRow(
            label = stringResource(R.string.account_opening_date),
            value = DateLabels.shortDate(TimeUtils.localDateOf(startTime), LocalDate.now(), LocalConfiguration.current.locales[0]),
            error = errorAt(AccountField.START),
            onClick = { pickingDate = true },
        )
        SheetFieldDivider()
        SheetSwitchRow(stringResource(R.string.account_interest_bearing), interest, enabled = !busy) {
            interest = it
            error = null
        }
        if (interest) {
            FieldNote(stringResource(R.string.account_interest_bearing_hint))
            SheetTextField(
                label = stringResource(R.string.account_annual_rate),
                value = rate,
                onValueChange = {
                    rate = it
                    error = null
                },
                error = errorAt(AccountField.RATE),
                enabled = !busy,
                keyboardType = KeyboardType.Decimal,
            )
            FieldNote(stringResource(R.string.account_annual_rate_hint))
        }
        if (onMerge != null) {
            SheetFieldDivider()
            SheetPickerRow(stringResource(R.string.account_merge), value = "", onClick = { state.leave(onMerge) })
        }
    }

    if (pickingDate) {
        DateWheelSheet(
            initialTime = startTime,
            onConfirm = {
                pickingDate = false
                error = null
                // 编辑时只改日期、保留原来的时分；新建时见 [newAccountStart]。
                pickedTime = if (original != null) it.takeIf { time -> time != original.initialBalanceTime }
                else newAccountStart(TimeUtils.localDateOf(it), ZonedDateTime.now()).takeIf { _ -> TimeUtils.localDateOf(it) != LocalDate.now() }
            },
            onDismiss = { pickingDate = false },
        )
    }
}

@Composable
private fun FieldNote(text: String) = Text(
    text,
    Modifier.padding(top = 6.dp),
    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** 账户类型：三列等宽的胶囊；名称放不下时（大字体、窄屏上的英文）减为两列、一列。 */
@Composable
private fun AccountTypeGrid(selected: AccountType, onSelect: (AccountType) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    val labels = AccountType.entries.map { accountTypeLabel(it) }
    val density = LocalDensity.current
    val widest = remember(labels, density) { with(density) { labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }.toDp() } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (3 downTo 2).firstOrNull { (maxWidth - 8.dp * (it - 1)) / it >= widest + ChipIconSpace } ?: 1
        Column(Modifier.selectableGroup()) {
            AccountType.entries.chunked(columns).forEach { types ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    types.forEach { type ->
                        ChoiceChip(
                            accountTypeLabel(type),
                            onClick = { onSelect(type) },
                            modifier = Modifier.weight(1f),
                            selected = type == selected,
                            icon = AccountVisuals.iconFor(type),
                            fill = true,
                        )
                    }
                    repeat(columns - types.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
