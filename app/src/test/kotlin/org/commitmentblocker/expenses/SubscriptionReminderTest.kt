package org.commitmentblocker.expenses

import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class SubscriptionReminderTest {

    @Test
    fun `7-day and 3-day reminders trigger once per renewal cycle and never duplicate`() {
        val start = LocalDate.of(2026, 12, 1)
        val renewal = LocalDate.of(2027, 1, 1)
        val sub = RecurringExpenseEntity(
            id = 1L,
            title = "Spotify",
            amountMinorUnits = 8_000L,
            currencyCode = "TZS",
            category = "Bills",
            dayOfMonth = 1,
            billingCycleDays = 30,
            startDateIso = start.toString(),
            nextRenewalDateIso = renewal.toString(),
            notify7DaysBefore = true,
            notify3DaysBefore = true
        )

        // 10 days before -> no alert
        val day10 = SubscriptionReminderMath.evaluate(sub, LocalDate.of(2026, 12, 22))
        assertEquals(ReminderAlertKind.NONE, day10.alertKind)

        // 7 days before -> fires 7-day alert once
        val day7 = SubscriptionReminderMath.evaluate(day10.updatedEntity, LocalDate.of(2026, 12, 25))
        assertEquals(7L, day7.daysRemaining)
        assertEquals(ReminderAlertKind.SEVEN_DAYS, day7.alertKind)

        // 6 days before -> already notified for 7-day window, no duplicate
        val day6 = SubscriptionReminderMath.evaluate(day7.updatedEntity, LocalDate.of(2026, 12, 26))
        assertEquals(ReminderAlertKind.NONE, day6.alertKind)

        // 3 days before -> fires 3-day alert once
        val day3 = SubscriptionReminderMath.evaluate(day6.updatedEntity, LocalDate.of(2026, 12, 29))
        assertEquals(3L, day3.daysRemaining)
        assertEquals(ReminderAlertKind.THREE_DAYS, day3.alertKind)

        // 2 days before -> no duplicate 3-day alert
        val day2 = SubscriptionReminderMath.evaluate(day3.updatedEntity, LocalDate.of(2026, 12, 30))
        assertEquals(ReminderAlertKind.NONE, day2.alertKind)
    }

    @Test
    fun `next renewal computes exact monthly and yearly cycles from past start dates`() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(
            LocalDate.of(2027, 1, 20),
            SubscriptionReminderMath.computeNextRenewalDate(today, 30, today)
        )
        assertEquals(
            LocalDate.of(2027, 1, 10),
            SubscriptionReminderMath.computeNextRenewalDate(LocalDate.of(2026, 11, 10), 30, today)
        )
        assertEquals(
            LocalDate.of(2027, 12, 20),
            SubscriptionReminderMath.computeNextRenewalDate(today, 365, today)
        )
    }
}
