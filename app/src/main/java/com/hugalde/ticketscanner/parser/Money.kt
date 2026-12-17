package com.hugalde.ticketscanner.parser

/** Money is stored as whole cents in a Long, so there are no floating point rounding errors. */

private val INPUT_AMOUNT = Regex("""^\d+(\.\d{1,2})?$""")

/**
 * Parses what a person types or OCR returns: "123", "123.5", "$1,234.50".
 * Returns null for anything that is not a plain non-negative amount.
 */
fun parseAmountToCents(text: String): Long? {
    val cleaned = text.replace("$", "").replace(",", "").replace(" ", "")
    if (!INPUT_AMOUNT.matches(cleaned)) return null
    val whole = cleaned.substringBefore('.').toLongOrNull() ?: return null
    val fraction = cleaned.substringAfter('.', "").padEnd(2, '0')
    return whole * 100 + fraction.toLong()
}

/** "123.45", the format used inside text fields. */
fun centsToInput(cents: Long): String {
    val abs = kotlin.math.abs(cents)
    val sign = if (cents < 0) "-" else ""
    return "$sign${abs / 100}.${(abs % 100).toString().padStart(2, '0')}"
}

/** "$1,234.50", the format shown to the user. */
fun formatPesos(cents: Long): String {
    val abs = kotlin.math.abs(cents)
    val sign = if (cents < 0) "-" else ""
    val whole = (abs / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    val fraction = (abs % 100).toString().padStart(2, '0')
    return "$sign\$$whole.$fraction"
}
