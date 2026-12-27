package org.commitmentblocker.persistence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoanEntityTest {

    @Test
    fun `remaining balance and settlement reflect partial and full repayments`() {
        val activeLoan = LoanEntity(
            borrowerName = "Alex",
            principalMinorUnits = 50_000L,
            repaidMinorUnits = 20_000L,
            currencyCode = "TZS",
            lentDateIso = "2026-04-01",
            dueDateIso = "2026-05-01"
        )
        assertEquals(30_000L, activeLoan.remainingMinorUnits)
        assertFalse(activeLoan.isSettled)

        val fullyRepaidByAmount = activeLoan.copy(repaidMinorUnits = 50_000L)
        assertEquals(0L, fullyRepaidByAmount.remainingMinorUnits)
        assertTrue(fullyRepaidByAmount.isSettled)

        val overpaidClampsToZero = activeLoan.copy(repaidMinorUnits = 65_000L)
        assertEquals(0L, overpaidClampsToZero.remainingMinorUnits)
        assertTrue(overpaidClampsToZero.isSettled)

        val explicitlySettled = activeLoan.copy(status = LoanEntity.STATUS_SETTLED)
        assertTrue(explicitlySettled.isSettled)
    }
}
