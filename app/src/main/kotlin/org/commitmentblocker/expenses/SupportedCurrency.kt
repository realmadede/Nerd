package org.commitmentblocker.expenses

import java.text.NumberFormat
import java.util.Locale

/**
 * Six supported local currencies, with Tanzanian Shilling (TZS) as the 6th and default.
 */
enum class SupportedCurrency(
    val code: String,
    val symbol: String,
    val displayName: String,
    val decimals: Int
) {
    USD("USD", "$", "US Dollar", 2),
    EUR("EUR", "€", "Euro", 2),
    GBP("GBP", "£", "British Pound", 2),
    KES("KES", "KSh", "Kenyan Shilling", 2),
    UGX("UGX", "USh", "Ugandan Shilling", 0),
    TZS("TZS", "TSh", "Tanzanian Shilling", 0);

    fun formatMinorUnits(minorUnits: Long): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
        }
        val majorValue = if (decimals == 0) {
            minorUnits.toDouble()
        } else {
            minorUnits.toDouble() / Math.pow(10.0, decimals.toDouble())
        }
        return "$symbol ${formatter.format(majorValue)}"
    }

    fun parseToMinorUnits(rawInput: String): Long? {
        val cleaned = rawInput.replace(",", "").trim()
        if (cleaned.isEmpty()) return null
        val parsed = cleaned.toDoubleOrNull() ?: return null
        if (parsed <= 0.0) return null
        return if (decimals == 0) {
            Math.round(parsed)
        } else {
            Math.round(parsed * Math.pow(10.0, decimals.toDouble()))
        }
    }

    companion object {
        val DEFAULT: SupportedCurrency = TZS

        fun fromCode(code: String?): SupportedCurrency =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: DEFAULT
    }
}

object ExpenseCategories {
    val ALL = listOf(
        "Food",
        "Transport",
        "Bills",
        "Study",
        "Health",
        "Personal",
        "Other"
    )
}
