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
}
