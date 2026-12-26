package io.github.twc528491.betterledger.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountDraftTest {

    @Test
    fun keepsWhatWasThereWhenTheInputIsNotAnAmount() {
        assertEquals("12.34", AmountDraft.edit("12.34", "12.345"))
        assertEquals("12", AmountDraft.edit("12", "12-"))
        assertEquals("1.2", AmountDraft.edit("1.2", "1.2.3"))
        assertEquals("1234567890", AmountDraft.edit("1234567890", "12345678901"))
        assertEquals("", AmountDraft.edit("5", ""))
    }

    @Test
    fun acceptsPastedGroupsAndDecimalCommas() {
        assertEquals("1234.50", AmountDraft.edit("", "1,234.50"))
        assertEquals("1234567", AmountDraft.edit("", "1,234,567"))
        assertEquals("12.5", AmountDraft.edit("", "12,5"))
        assertEquals("0.5", AmountDraft.edit("", ".5"))
    }

    @Test
    fun startsWithoutEmptyDecimalsAndReadsBackTheSameAmount() {
        assertEquals("7000", AmountDraft.of(700_000))
        assertEquals("25.10", AmountDraft.of(2_510))
        assertEquals("", AmountDraft.of(null))
        assertEquals(700_000L, AmountDraft.minorOf("7000."))
        assertNull(AmountDraft.minorOf(""))
    }
}
