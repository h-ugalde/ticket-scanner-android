package com.hugalde.ticketscanner.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {

    @Test
    fun `parses typed amounts`() {
        assertEquals(12300L, parseAmountToCents("123"))
        assertEquals(12350L, parseAmountToCents("123.5"))
        assertEquals(12345L, parseAmountToCents("123.45"))
        assertEquals(123450L, parseAmountToCents("$1,234.50"))
        assertEquals(5L, parseAmountToCents("0.05"))
    }

    @Test
    fun `rejects anything else`() {
        assertNull(parseAmountToCents(""))
        assertNull(parseAmountToCents("abc"))
        assertNull(parseAmountToCents("-5.00"))
        assertNull(parseAmountToCents("1.234"))
        assertNull(parseAmountToCents("12.3.4"))
    }

    @Test
    fun `formats for input and display`() {
        assertEquals("1234.50", centsToInput(123450))
        assertEquals("0.05", centsToInput(5))
        assertEquals("$1,234.50", formatPesos(123450))
        assertEquals("$0.00", formatPesos(0))
        assertEquals("$1,234,567.89", formatPesos(123456789))
        assertEquals("-$5.00", formatPesos(-500))
    }
}
