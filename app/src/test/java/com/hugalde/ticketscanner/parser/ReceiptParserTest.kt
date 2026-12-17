package com.hugalde.ticketscanner.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReceiptParserTest {

    private val today = LocalDate.of(2026, 12, 17)

    private fun parse(text: String) = ReceiptParser.parse(text.trimIndent(), today)

    @Test
    fun `typical convenience store ticket`() {
        val result = parse(
            """
            OXXO TLALNEPANTLA CENTRO
            R.F.C. ABC010101XYZ
            AV. MEXICO 123 COL. CENTRO
            FECHA: 12/12/2026 14:32
            FOLIO 004521
            COCA COLA 600ML      18.00
            SABRITAS ORIGINAL    19.50
            SUBTOTAL             32.33
            IVA 16%               5.17
            TOTAL                37.50
            EFECTIVO             50.00
            CAMBIO               12.50
            """,
        )

        assertEquals("Oxxo Tlalnepantla Centro", result.merchant)
        assertEquals(LocalDate.of(2026, 12, 12), result.date)
        assertEquals(3750L, result.totalCents)
        assertEquals(517L, result.taxCents)
    }

    @Test
    fun `amount on the line below TOTAL, with thousands separator`() {
        val result = parse(
            """
            SUPER LA ESQUINA
            05-NOV-2026
            LECHE 1L 28.90
            TOTAL
            ${'$'} 1,234.50
            """,
        )

        assertEquals(123450L, result.totalCents)
        assertEquals(LocalDate.of(2026, 11, 5), result.date)
    }

    @Test
    fun `item count and subtotal are not mistaken for the total`() {
        val result = parse(
            """
            PAPELERIA EL LAPIZ
            TOTAL DE ARTICULOS: 3
            SUBTOTAL 211.21
            IVA 16.00% 33.79
            TOTAL A PAGAR ${'$'}245.00
            """,
        )

        assertEquals(24500L, result.totalCents)
        assertEquals(3379L, result.taxCents)
    }

    @Test
    fun `without a TOTAL line, falls back to the largest amount that is not cash or change`() {
        val result = parse(
            """
            TACOS DON PEPE
            3 TACOS PASTOR 75.00
            1 REFRESCO 25.00
            EFECTIVO 200.00
            CAMBIO 100.00
            """,
        )

        assertEquals(7500L, result.totalCents)
    }

    @Test
    fun `date formats`() {
        assertEquals(LocalDate.of(2026, 3, 1), parse("TIENDA\nFECHA 2026-03-01").date)
        assertEquals(LocalDate.of(2026, 1, 3), parse("TIENDA\n3/1/26").date)
        assertEquals(LocalDate.of(2026, 12, 15), parse("TIENDA\n15 DIC 2026").date)
        assertEquals(LocalDate.of(2026, 12, 15), parse("TIENDA\n15 de diciembre de 2026").date)
        assertEquals(LocalDate.of(2026, 8, 9), parse("TIENDA\n09/AGO/2026").date)
    }

    @Test
    fun `first date in the text wins`() {
        val result = parse("TIENDA\nFECHA 10/12/2026\nCADUCA 20/12/2026")
        assertEquals(LocalDate.of(2026, 12, 10), result.date)
    }

    @Test
    fun `implausible dates are rejected`() {
        assertNull(parse("TIENDA\n12/12/2036").date) // misread year, in the future
        assertNull(parse("TIENDA\n31/02/2026").date) // not a real date
        assertNull(parse("TIENDA\n01/01/1985").date) // too old
    }

    @Test
    fun `merchant skips address and fiscal lines`() {
        val result = parse(
            """
            TICKET DE VENTA
            R.F.C. ABC010101XYZ
            Farmacia San Angel
            """,
        )
        assertEquals("Farmacia San Angel", result.merchant)
    }

    @Test
    fun `tax is ignored when it is not smaller than the total`() {
        // A misread tax line must not exceed the total.
        val result = parse("TIENDA\nIVA 99.00\nTOTAL 50.00")
        assertNull(result.taxCents)
        assertEquals(5000L, result.totalCents)
    }

    @Test
    fun `empty or unreadable text gives all nulls`() {
        assertEquals(ParsedReceipt(null, null, null, null), parse(""))
        assertEquals(ParsedReceipt(null, null, null, null), parse("@@ ## ~~"))
    }
}
