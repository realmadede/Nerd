package org.commitmentblocker.expenses

import org.commitmentblocker.update.SemVer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NerdFeaturesUnitTest {

    @Test
    fun `supported currencies has exactly 6 currencies with TZS sixth and default`() {
        val all = SupportedCurrency.entries
        assertEquals(6, all.size)
        assertEquals(SupportedCurrency.TZS, all.last())
        assertEquals(SupportedCurrency.TZS, SupportedCurrency.DEFAULT)
        assertEquals(SupportedCurrency.TZS, SupportedCurrency.fromCode(null))
        assertEquals(SupportedCurrency.USD, SupportedCurrency.fromCode("USD"))
    }

    @Test
    fun `formats and parses TZS and USD minor units cleanly`() {
        assertEquals(25_000L, SupportedCurrency.TZS.parseToMinorUnits("25,000"))
        assertEquals("TSh 25,000", SupportedCurrency.TZS.formatMinorUnits(25_000L))

        assertEquals(1250L, SupportedCurrency.USD.parseToMinorUnits("12.50"))
        assertEquals("$ 12.50", SupportedCurrency.USD.formatMinorUnits(1250L))

        assertNull(SupportedCurrency.TZS.parseToMinorUnits("-100"))
        assertNull(SupportedCurrency.TZS.parseToMinorUnits("0"))
    }

    @Test
    fun `semantic version comparison detects newer releases accurately`() {
        val v1 = SemVer.parse("1.0.0")!!
        val v11 = SemVer.parse("v1.1.0")!!
        val v2 = SemVer.parse("v2.0.0-beta.1")!!

        assertTrue(v11 > v1)
        assertTrue(v2 > v11)
        assertEquals(0, v1.compareTo(SemVer.parse("v1.0.0")!!))
    }
}
