package com.hugalde.ticketscanner.parser

import java.time.DateTimeException
import java.time.LocalDate

data class ParsedReceipt(
    val merchant: String?,
    val date: LocalDate?,
    val totalCents: Long?,
    val taxCents: Long?,
)

/**
 * Pulls the store, date, total and IVA out of the raw text of a Mexican retail ticket.
 *
 * OCR output is messy, so this is a set of tolerant heuristics, not a strict grammar.
 * It is plain Kotlin with no Android dependencies, so it is covered by fast JVM unit tests.
 * Anything it cannot find comes back as null and the user fills it in on the edit screen.
 */
object ReceiptParser {

    // 1,234.50  |  37.50  |  1234.50   (two decimals are required, so "16%" or "5 pzas" never match)
    private val AMOUNT = Regex("""(?<![\d.,])(\d{1,3}(?:,\d{3})+|\d+)\.(\d{2})(?!\d)""")
    private val PERCENT = Regex("""\d+(?:\.\d+)?\s*%""")
    private val AMOUNT_ONLY_LINE = Regex("""^\W*(\d{1,3}(?:,\d{3})+|\d+)\.(\d{2})\W*$""")

    private val SUBTOTAL_WORDS = listOf("SUBTOTAL", "SUB TOTAL", "SUB-TOTAL")
    private val NOT_A_TOTAL_WORDS = listOf("IVA", "IMPUESTO", "TAX", "AHORRO", "DESCUENTO", "CAMBIO", "CHANGE")
    private val TENDER_WORDS = listOf("EFECTIVO", "CAMBIO", "RECIBIDO", "TARJETA", "PAGO", "CASH", "CHANGE", "DEBITO", "CREDITO")
    private val TAX_WORDS = listOf("IVA", "IMPUESTO", "TAX")

    private val NUMERIC_DATE = Regex("""\b(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4}|\d{2})\b""")
    private val ISO_DATE = Regex("""\b(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})\b""")
    private val NAMED_MONTH_DATE = Regex(
        """\b(\d{1,2})[\s/\-.]*(?:DE\s+)?(ENE|JAN|FEB|MAR|ABR|APR|MAY|JUN|JUL|AGO|AUG|SEP|OCT|NOV|DIC|DEC)[A-Z]*[\s/\-.,]*(?:DE\s+)?(\d{4}|\d{2})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val MONTHS = mapOf(
        "ENE" to 1, "JAN" to 1, "FEB" to 2, "MAR" to 3, "ABR" to 4, "APR" to 4, "MAY" to 5, "JUN" to 6,
        "JUL" to 7, "AGO" to 8, "AUG" to 8, "SEP" to 9, "OCT" to 10, "NOV" to 11, "DIC" to 12, "DEC" to 12,
    )

    private val NOT_A_MERCHANT_WORDS = listOf(
        "TICKET", "FACTURA", "RFC", "R.F.C", "FECHA", "FOLIO", "TEL", "WWW", "HTTP", "SUCURSAL",
        "CALLE", "COL.", "AV.", "C.P", "GRACIAS", "BIENVENIDO", "CAJA", "CAJERO",
    )

    fun parse(text: String, today: LocalDate = LocalDate.now()): ParsedReceipt {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val total = findTotal(lines)
        return ParsedReceipt(
            merchant = findMerchant(lines),
            date = findDate(text, today),
            totalCents = total,
            taxCents = findTax(lines, total),
        )
    }

    // ---- amounts ---------------------------------------------------------------------------

    private fun amountsIn(line: String): List<Long> =
        AMOUNT.findAll(PERCENT.replace(line, " ")).mapNotNull { match ->
            parseAmountToCents("${match.groupValues[1]}.${match.groupValues[2]}")
        }.toList()

    private fun containsAny(line: String, words: List<String>) = words.any { line.contains(it) }

    private fun findTotal(lines: List<String>): Long? {
        val candidates = mutableListOf<Long>()
        lines.forEachIndexed { index, line ->
            val upper = line.uppercase()
            if (!upper.contains("TOTAL")) return@forEachIndexed
            if (containsAny(upper, SUBTOTAL_WORDS) || containsAny(upper, NOT_A_TOTAL_WORDS)) return@forEachIndexed
            val onLine = amountsIn(line)
            if (onLine.isNotEmpty()) {
                candidates += onLine.last()
            } else {
                // OCR often puts the amount on the line below the word TOTAL.
                val next = lines.getOrNull(index + 1)
                if (next != null && AMOUNT_ONLY_LINE.matches(next)) candidates += amountsIn(next)
            }
        }
        if (candidates.isNotEmpty()) return candidates.max()

        // No TOTAL line: use the largest amount that is not cash handed over, change or tax.
        return lines
            .filterNot { containsAny(it.uppercase(), TENDER_WORDS + TAX_WORDS) }
            .flatMap { amountsIn(it) }
            .maxOrNull()
    }

    private fun findTax(lines: List<String>, total: Long?): Long? =
        lines
            .filter { containsAny(it.uppercase(), TAX_WORDS) }
            .mapNotNull { amountsIn(it).lastOrNull() }
            .filter { total == null || it < total }
            .maxOrNull()

    // ---- date ------------------------------------------------------------------------------

    private fun findDate(text: String, today: LocalDate): LocalDate? {
        val found = mutableListOf<Pair<Int, LocalDate>>() // position in the text, date

        fun add(position: Int, year: String, month: Int, day: Int) {
            val fullYear = if (year.length == 2) 2000 + year.toInt() else year.toInt()
            val date = try {
                LocalDate.of(fullYear, month, day)
            } catch (e: DateTimeException) {
                return
            }
            // A misread digit often produces a date in the future or in the distant past.
            if (date.isAfter(today.plusDays(1)) || date.year < 2000) return
            found += position to date
        }

        NUMERIC_DATE.findAll(text).forEach {
            add(it.range.first, it.groupValues[3], it.groupValues[2].toInt(), it.groupValues[1].toInt())
        }
        ISO_DATE.findAll(text).forEach {
            add(it.range.first, it.groupValues[1], it.groupValues[2].toInt(), it.groupValues[3].toInt())
        }
        NAMED_MONTH_DATE.findAll(text).forEach {
            val month = MONTHS[it.groupValues[2].uppercase()] ?: return@forEach
            add(it.range.first, it.groupValues[3], month, it.groupValues[1].toInt())
        }
        return found.minByOrNull { it.first }?.second
    }

    // ---- merchant --------------------------------------------------------------------------

    private fun findMerchant(lines: List<String>): String? {
        val line = lines.take(8).firstOrNull { looksLikeMerchant(it) } ?: return null
        val cleaned = line.replace(Regex("""\s+"""), " ")
        return if (cleaned == cleaned.uppercase()) titleCase(cleaned) else cleaned
    }

    private fun looksLikeMerchant(line: String): Boolean {
        val upper = line.uppercase()
        val letters = line.count { it.isLetter() }
        if (letters < 3 || line.length > 40) return false
        if (letters.toDouble() / line.count { !it.isWhitespace() } < 0.6) return false
        if (containsAny(upper, NOT_A_MERCHANT_WORDS)) return false
        return amountsIn(line).isEmpty() && !NUMERIC_DATE.containsMatchIn(line)
    }

    private fun titleCase(text: String): String =
        text.lowercase().split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
}
