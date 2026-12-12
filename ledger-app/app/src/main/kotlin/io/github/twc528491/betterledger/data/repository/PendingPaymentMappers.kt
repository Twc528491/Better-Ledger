package io.github.twc528491.betterledger.data.repository

import io.github.twc528491.betterledger.data.local.entity.ChannelAccountMappingEntity
import io.github.twc528491.betterledger.data.local.entity.MerchantAliasEntity
import io.github.twc528491.betterledger.data.local.entity.PendingPaymentEntity
import io.github.twc528491.betterledger.domain.model.ChannelAccountMapping
import io.github.twc528491.betterledger.domain.model.MerchantAlias
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentFlags
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus

fun MerchantAliasEntity.toDomain() = MerchantAlias(
    id = id,
    ledgerId = ledgerId,
    patternKey = patternKey,
    rawSample = rawSample,
    merchantId = merchantId,
    hitCount = hitCount,
    lastUsedAt = lastUsedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun ChannelAccountMappingEntity.toDomain() = ChannelAccountMapping(
    channelKey = channelKey,
    currency = currency,
    accountId = accountId,
    updatedAt = updatedAt,
)

fun PendingPaymentEntity.toDomain() = PendingPayment(
    id = id,
    ledgerId = ledgerId,
    channelKey = channelKey,
    rawMerchant = rawMerchant,
    predictedType = predictedType,
    amount = amount,
    currency = currency,
    predictedAccountId = predictedAccountId,
    predictedTargetAccountId = predictedTargetAccountId,
    predictedCategoryId = predictedCategoryId,
    predictedMerchantId = predictedMerchantId,
    confidenceLevel = confidenceLevel,
    flags = PendingPaymentFlags.parse(flags),
    dedupFingerprint = dedupFingerprint,
    mergedSourceSummary = mergedSourceSummary,
    status = runCatching { PendingPaymentStatus.valueOf(status) }.getOrDefault(PendingPaymentStatus.PENDING),
    occurredAt = occurredAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun PendingPayment.toEntity() = PendingPaymentEntity(
    id = id,
    ledgerId = ledgerId,
    channelKey = channelKey,
    rawMerchant = rawMerchant,
    predictedType = predictedType,
    amount = amount,
    currency = currency,
    predictedAccountId = predictedAccountId,
    predictedTargetAccountId = predictedTargetAccountId,
    predictedCategoryId = predictedCategoryId,
    predictedMerchantId = predictedMerchantId,
    confidenceLevel = confidenceLevel,
    flags = PendingPaymentFlags.encode(flags),
    dedupFingerprint = dedupFingerprint,
    mergedSourceSummary = mergedSourceSummary,
    status = status.name,
    occurredAt = occurredAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
