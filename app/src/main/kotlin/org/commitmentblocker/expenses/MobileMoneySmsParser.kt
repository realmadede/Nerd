package org.commitmentblocker.expenses

data class ParsedMobileMoneyTransaction(
    val provider: String,
    val currency: SupportedCurrency,
    val amountMinorUnits: Long,
    val title: String,
    val rawSnippet: String
)

/**
 * 100% offline, on-device parser for East African mobile money debit SMS messages:
 * - Vodacom M-Pesa (TZ) & Safaricom M-Pesa (KE)
 * - Mixx by Yas / Tigo Pesa (TZ)
 * - Airtel Money (TZ / KE / UG)
 * - Halopesa (TZ)
 *
 * Ignores incoming/received credits; detects outgoing payments, transfers, and purchases only.
 */
object MobileMoneySmsParser {

    private val DEBIT_KEYWORDS = listOf(
        "umelipa", "umetuma", "umetoa", "paid", "sent", "withdrawn", "bought", "lipa", "payment of"
    )
    private val CREDIT_IGNORE_KEYWORDS = listOf(
        "umepokea", "you have received", "received tsh", "received ksh", "received ugx"
    )

    private val AMOUNT_REGEX = Regex(
        """(?i)(TSh|TZS|Ksh|KES|UGX|USh|USD)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    )

    private val RECIPIENT_REGEX = Regex(
        """(?i)(?:to|kwa|for|paid to)\s+([A-Za-z0-9 ._-]{2,32})"""
    )

    fun parseDebitSms(sender: String, body: String): ParsedMobileMoneyTransaction? {
        val lower = body.lowercase()
        val provider = detectProvider(sender, lower) ?: return null

        // Ignore incoming money received
        if (CREDIT_IGNORE_KEYWORDS.any { lower.contains(it) }) return null
        if (DEBIT_KEYWORDS.none { lower.contains(it) }) return null

        val match = AMOUNT_REGEX.find(body) ?: return null
        val rawCurrency = match.groupValues[1].uppercase()
        val rawAmount = match.groupValues[2]

        val currency = when (rawCurrency) {
            "TSH", "TZS" -> SupportedCurrency.TZS
            "KSH", "KES" -> SupportedCurrency.KES
            "USH", "UGX" -> SupportedCurrency.UGX
            "USD" -> SupportedCurrency.USD
            else -> SupportedCurrency.DEFAULT
        }

        val minorUnits = currency.parseToMinorUnits(rawAmount) ?: return null
        val recipient = RECIPIENT_REGEX.find(body)?.groupValues?.getOrNull(1)?.trim()
        val title = if (!recipient.isNullOrBlank()) "$provider · $recipient" else "$provider payment"

        return ParsedMobileMoneyTransaction(
            provider = provider,
            currency = currency,
            amountMinorUnits = minorUnits,
            title = title.take(48),
            rawSnippet = body.take(120)
        )
    }

    private fun detectProvider(sender: String, bodyLower: String): String? {
        val combined = "${sender.lowercase()} $bodyLower"
        return when {
            combined.contains("m-pesa") || combined.contains("mpesa") -> "M-Pesa"
            combined.contains("mixx") || combined.contains("tigopesa") || combined.contains("tigo pesa") -> "Mixx / Tigo Pesa"
            combined.contains("airtel") -> "Airtel Money"
            combined.contains("halopesa") || combined.contains("halo pesa") -> "Halopesa"
            else -> null
        }
    }
}
