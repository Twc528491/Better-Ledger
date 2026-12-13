package io.github.twc528491.betterledger.sensing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.sensing.DebugNotificationInjector.DebugPreset
import io.github.twc528491.betterledger.sensing.DebugNotificationInjector.DebugScenario
import io.github.twc528491.betterledger.ui.common.LedgerCard
import io.github.twc528491.betterledger.ui.common.rememberHapticLight
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing

/**
 * Debug 构建专属模拟通知注入面板（位于 `src/debug/`，release 构建自动切换为空实现）。
 */
object SensingDebugBridge {
    const val isSupported: Boolean = true

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun DebugInjectionSection(
        autoBookkeepingEnabled: Boolean,
        samplingEnabled: Boolean,
        onOpenSamples: () -> Unit,
        onOpenPending: () -> Unit,
    ) {
        val context = LocalContext.current
        val hapticLight = rememberHapticLight()
        var lastResultMessage by remember { mutableStateOf<String?>(null) }

        fun formatSingleResult(presetLabel: String, result: SignalProcessResult): String {
            val detail = when {
                !result.decision.accepted -> context.getString(
                    R.string.debug_sensing_result_rejected,
                    result.decision.rejectionReason?.name.orEmpty(),
                )
                result.recordedSampleId != null -> context.getString(
                    R.string.debug_sensing_result_recorded,
                    result.decision.category?.name.orEmpty(),
                )
                else -> context.getString(
                    R.string.debug_sensing_result_accepted_formal,
                    result.decision.category?.name.orEmpty(),
                )
            }
            return "$presetLabel: $detail"
        }

        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs)) {
            Text(
                text = stringResource(R.string.debug_sensing_group_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LedgerCard {
                Text(
                    text = stringResource(R.string.debug_sensing_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!samplingEnabled && !autoBookkeepingEnabled) {
                    Text(
                        text = stringResource(R.string.debug_sensing_both_off_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                } else if (!samplingEnabled) {
                    Text(
                        text = stringResource(R.string.debug_sensing_sampling_off_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // 阶段 3 实时闭环场景一键投递
                Text(
                    text = stringResource(R.string.debug_sensing_scenarios_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                ) {
                    DebugScenario.entries.forEach { scenario ->
                        val label = stringResource(scenarioLabelRes(scenario))
                        FilledTonalButton(
                            onClick = {
                                hapticLight()
                                val results = DebugNotificationInjector.injectScenario(context, scenario)
                                val accepted = results.count { it.decision.accepted }
                                lastResultMessage = context.getString(
                                    R.string.debug_sensing_scenario_dispatched,
                                    label,
                                    accepted,
                                    results.size,
                                )
                            },
                        ) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                ) {
                    TextButton(onClick = onOpenPending) {
                        Text(stringResource(R.string.debug_sensing_open_pending))
                    }
                    TextButton(onClick = onOpenSamples) {
                        Text(stringResource(R.string.debug_sensing_open_samples))
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 阶段 2 预过滤与脱敏采样套件
                Button(
                    onClick = {
                        hapticLight()
                        val results = DebugNotificationInjector.injectStandardVerificationSuite(context)
                        val accepted = results.count { it.second.decision.accepted }
                        val rejected = results.size - accepted
                        val recorded = results.count { it.second.recordedSampleId != null }
                        lastResultMessage = context.getString(
                            R.string.debug_sensing_suite_summary,
                            accepted,
                            rejected,
                            recorded,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.debug_sensing_run_all))
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
                ) {
                    DebugPreset.entries.forEach { preset ->
                        val label = stringResource(presetLabelRes(preset))
                        OutlinedButton(
                            onClick = {
                                hapticLight()
                                val res = DebugNotificationInjector.injectPreset(context, preset)
                                lastResultMessage = formatSingleResult(label, res)
                            },
                        ) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                lastResultMessage?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    private fun scenarioLabelRes(scenario: DebugScenario): Int = when (scenario) {
        DebugScenario.REGULAR_EXPENSE -> R.string.debug_sensing_scenario_regular
        DebugScenario.SUSPECTED_DUPLICATE_PAIR -> R.string.debug_sensing_scenario_duplicate_pair
        DebugScenario.CROSS_SOURCE_MERGE_PAIR -> R.string.debug_sensing_scenario_cross_source_pair
        DebugScenario.WITHDRAWAL_TRANSFER -> R.string.debug_sensing_scenario_transfer
        DebugScenario.REFUND -> R.string.debug_sensing_scenario_refund
        DebugScenario.EARLY_TIME_EXPENSE -> R.string.debug_sensing_scenario_early_time
    }

    private fun presetLabelRes(preset: DebugPreset): Int = when (preset) {
        DebugPreset.WECHAT_REAL_PAYMENT -> R.string.debug_sensing_preset_wechat_real
        DebugPreset.WECHAT_SPOOFED_FRIEND_CHAT -> R.string.debug_sensing_preset_wechat_spoof_friend
        DebugPreset.WECHAT_SPOOFED_GROUP_CHAT -> R.string.debug_sensing_preset_wechat_spoof_group
        DebugPreset.SMS_VERIFICATION_CODE -> R.string.debug_sensing_preset_sms_otp
        DebugPreset.BANK_TRANSACTION_SMS -> R.string.debug_sensing_preset_bank_sms
        DebugPreset.BANK_APP_TRANSACTION -> R.string.debug_sensing_preset_bank_app
        DebugPreset.ALIPAY_REAL_PAYMENT -> R.string.debug_sensing_preset_alipay_real
        DebugPreset.UNIONPAY_REAL_PAYMENT -> R.string.debug_sensing_preset_unionpay_real
        DebugPreset.NON_WHITELISTED_APP -> R.string.debug_sensing_preset_non_whitelisted
    }
}
