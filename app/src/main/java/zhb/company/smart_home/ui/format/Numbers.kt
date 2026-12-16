package zhb.company.smart_home.ui.format

import java.util.Locale

/**
 * Numbers as they are shown, with the Serbian decimal comma ("22,5"). Only for display: what is
 * sent to the nodes or parsed back uses a decimal point.
 */
object Numbers {
    private val LOCALE = Locale.forLanguageTag("sr-Latn")

    fun decimal(value: Double, decimals: Int = 1): String = String.format(LOCALE, "%.${decimals}f", value)

    fun decimal(value: Float, decimals: Int = 1): String = decimal(value.toDouble(), decimals)

    /**
     * The size of the first number in a shown text, to tell whether a new text is more or less:
     * "cilj 22,5°" -> 22.5, "−141 W" -> -141, "4,64 kW" -> 4640. Null without a number and for a
     * time of day ("06:00").
     */
    fun magnitude(text: String): Double? {
        val m = NUMBER.find(text) ?: return null
        if (text.getOrNull(m.range.last + 1) == ':') return null
        val value = m.value.replace('−', '-').replace(',', '.').toDoubleOrNull() ?: return null
        // "950 W" -> "1,02 kW" is a rise.
        return when (text.substring(m.range.last + 1).trimStart().firstOrNull()) {
            'k' -> value * 1_000
            'M' -> value * 1_000_000
            else -> value
        }
    }

    private val NUMBER = Regex("""[-−]?\d+(?:[.,]\d+)?""")
}
