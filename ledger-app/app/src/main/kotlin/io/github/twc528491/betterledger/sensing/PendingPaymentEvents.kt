package io.github.twc528491.betterledger.sensing

import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import io.github.twc528491.betterledger.domain.sensing.RecentPaymentCandidate

/** 由待确认记录还原支付事件，用于在小窗和胶囊里重新预测（不含任何通知原文）。 */
internal fun PendingPayment.toEvent(
    type: TransactionType = predictedType,
    currency: String = this.currency,
): ParsedPaymentEvent = ParsedPaymentEvent(
    amount = amount.coerceAtLeast(1L),
    type = type,
    currency = currency,
    channelKey = channelKey,
    cardLast4 = channelKey
        .takeIf { it.startsWith("bank_card_") }
        ?.removePrefix("bank_card_")
        ?.takeIf { it.isNotBlank() },
    rawMerchant = rawMerchant,
    cleanedMerchant = rawMerchant?.let { MerchantNameNormalizer.clean(it) },
    patternKey = rawMerchant?.let { MerchantNameNormalizer.patternKey(it) },
    isRefund = isRefund,
    occurredAt = occurredAt,
    postTime = occurredAt,
    dedupFingerprint = dedupFingerprint.ifBlank { id },
    sourceCategory = RecentPaymentCandidate.inferSourceCategory(channelKey),
)
