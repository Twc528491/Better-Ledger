package io.github.twc528491.betterledger.data.repository

import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentFlags
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingPaymentModelTest {

    @Test
    fun `PendingPaymentFlags 编解码去重排序并忽略空白`() {
        val encoded = PendingPaymentFlags.encode(
            listOf(" REFUND ", "", "SUSPECTED_DUPLICATE", "REFUND", "CROSS_SOURCE_MERGED"),
        )
        assertEquals("CROSS_SOURCE_MERGED,REFUND,SUSPECTED_DUPLICATE", encoded)
        assertEquals(
            setOf(
                PendingPaymentFlags.CROSS_SOURCE_MERGED,
                PendingPaymentFlags.REFUND,
                PendingPaymentFlags.SUSPECTED_DUPLICATE,
            ),
            PendingPaymentFlags.parse(encoded),
        )
        assertTrue(PendingPaymentFlags.parse("").isEmpty())
        assertTrue(PendingPaymentFlags.parse(" , , ").isEmpty())
    }

    @Test
    fun `normalizePatternKey 合并空白并忽略大小写`() {
        assertEquals("luckin coffee", PendingPaymentRepository.normalizePatternKey("  Luckin   Coffee \t "))
        assertEquals("", PendingPaymentRepository.normalizePatternKey("   "))
    }

    @Test
    fun `canAutoConfirm 在满足所有安全条件时允许否则降级`() {
        val baseExpense = PendingPayment(
            id = "p1",
            ledgerId = "l1",
            channelKey = "wechat_pay",
            rawMerchant = "瑞幸咖啡",
            predictedType = TransactionType.EXPENSE,
            amount = 1590L,
            currency = "CNY",
            predictedAccountId = "a1",
            predictedTargetAccountId = null,
            predictedCategoryId = "c1",
            predictedMerchantId = "m1",
            confidenceLevel = "HIGH",
            flags = emptySet(),
            dedupFingerprint = "fp1",
            mergedSourceSummary = null,
            status = PendingPaymentStatus.PENDING,
            occurredAt = 1000L,
            createdAt = 1000L,
            updatedAt = 1000L,
        )

        fun validation(
            payment: PendingPayment = baseExpense,
            ledgerAvailable: Boolean = true,
            ledgerFallbackApplied: Boolean = false,
            currencyMatchesLedger: Boolean = true,
            accountFallbackApplied: Boolean = false,
            targetAccountCleared: Boolean = false,
            categoryCleared: Boolean = false,
            merchantCleared: Boolean = false,
            requiresEarlyTimeConfirmation: Boolean = false,
        ) = PendingPaymentValidation(
            payment = payment,
            ledgerAvailable = ledgerAvailable,
            ledgerFallbackApplied = ledgerFallbackApplied,
            currencyMatchesLedger = currencyMatchesLedger,
            accountFallbackApplied = accountFallbackApplied,
            targetAccountCleared = targetAccountCleared,
            categoryCleared = categoryCleared,
            merchantCleared = merchantCleared,
            requiresEarlyTimeConfirmation = requiresEarlyTimeConfirmation,
        )

        assertTrue(validation().canAutoConfirm)
        assertFalse(validation(payment = baseExpense.copy(status = PendingPaymentStatus.CONFIRMED)).canAutoConfirm)
        assertFalse(validation(payment = baseExpense.copy(status = PendingPaymentStatus.DISMISSED)).canAutoConfirm)
        assertFalse(validation(payment = baseExpense.copy(amount = 0L)).canAutoConfirm)
        assertFalse(validation(payment = baseExpense.copy(amount = -100L)).canAutoConfirm)
        assertFalse(validation(ledgerAvailable = false).canAutoConfirm)
        assertFalse(validation(ledgerFallbackApplied = true).canAutoConfirm)
        assertFalse(validation(currencyMatchesLedger = false).canAutoConfirm)
        assertFalse(validation(accountFallbackApplied = true).canAutoConfirm)
        assertFalse(validation(targetAccountCleared = true).canAutoConfirm)
        assertFalse(validation(categoryCleared = true).canAutoConfirm)
        assertFalse(validation(merchantCleared = true).canAutoConfirm)
        assertFalse(validation(requiresEarlyTimeConfirmation = true).canAutoConfirm)
        assertFalse(validation(payment = baseExpense.copy(predictedCategoryId = null)).canAutoConfirm)
        assertFalse(validation(payment = baseExpense.copy(predictedAccountId = null)).canAutoConfirm)
        assertFalse(
            validation(
                payment = baseExpense.copy(flags = setOf(PendingPaymentFlags.SUSPECTED_DUPLICATE)),
            ).canAutoConfirm,
        )
        assertFalse(
            validation(
                payment = baseExpense.copy(flags = setOf(PendingPaymentFlags.CROSS_SOURCE_MERGED)),
            ).canAutoConfirm,
        )
        assertFalse(
            validation(
                payment = baseExpense.copy(flags = setOf(PendingPaymentFlags.REFUND)),
            ).canAutoConfirm,
        )

        val validTransfer = baseExpense.copy(
            predictedType = TransactionType.TRANSFER,
            predictedCategoryId = null,
            predictedTargetAccountId = "a2",
        )
        assertTrue(validation(payment = validTransfer).canAutoConfirm)
        assertFalse(validation(payment = validTransfer.copy(predictedTargetAccountId = null)).canAutoConfirm)
        assertFalse(validation(payment = validTransfer.copy(predictedTargetAccountId = "a1")).canAutoConfirm)
    }
}
