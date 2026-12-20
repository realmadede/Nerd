package org.commitmentblocker.expenses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MobileMoneySmsParserTest {

    @Test
    fun `parses Tanzanian M-Pesa and Mixx debit SMS and ignores incoming credits`() {
        val mpesaDebit = MobileMoneySmsParser.parseDebitSms(
            sender = "M-PESA",
            body = "Confirmed. Umelipa TSh 15,000 kwa SUPERMARKET DAR. Salio lako ni TSh 40,000."
        )
        assertNotNull(mpesaDebit)
        assertEquals(SupportedCurrency.TZS, mpesaDebit!!.currency)
        assertEquals(15_000L, mpesaDebit.amountMinorUnits)
        assertEquals("M-Pesa", mpesaDebit.provider)

        val mixxDebit = MobileMoneySmsParser.parseDebitSms(
            sender = "Mixx by Yas",
            body = "Umetuma TZS 8,500 kwa JOHN DOE."
        )
        assertNotNull(mixxDebit)
        assertEquals(8_500L, mixxDebit!!.amountMinorUnits)

        val incomingCredit = MobileMoneySmsParser.parseDebitSms(
            sender = "M-PESA",
            body = "Umepokea TSh 50,000 kutoka JANE DOE."
        )
        assertNull(incomingCredit)
    }
}
