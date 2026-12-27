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

    @Test
    fun `new subscription logs its current billing cycle into expenses once without duplicating`() {
        val today = LocalDate.of(2026, 12, 27)
        val sub = RecurringExpenseEntity(
            id = 2L,
            title = "Netflix",
            amountMinorUnits = 15_000L,
            currencyCode = "TZS",
            category = "Bills",
            dayOfMonth = 27,
            billingCycleDays = 30,
            startDateIso = "2026-12-27",
            nextRenewalDateIso = "2027-01-27"
        )

        // First evaluation logs today's active billing cycle immediately
        val first = SubscriptionReminderMath.evaluate(sub, today)
        assertEquals(true, first.shouldAutoLogRenewal)
        assertEquals("2026-12-27", first.autoLogDateIso)
        assertEquals("2026-12-27", first.updatedEntity.lastLoggedMonthIso)

        // Re-evaluating the same day or later in the same cycle does NOT duplicate
        val second = SubscriptionReminderMath.evaluate(first.updatedEntity, LocalDate.of(2027, 1, 10))
        assertEquals(false, second.shouldAutoLogRenewal)

        // On the next renewal date, it logs the new cycle once
        val renewalDay = SubscriptionReminderMath.evaluate(second.updatedEntity, LocalDate.of(2027, 1, 27))
        assertEquals(true, renewalDay.shouldAutoLogRenewal)
        assertEquals("2027-01-27", renewalDay.autoLogDateIso)
    }

    @Test
    fun `month-end billing anchored to startDate does not permanently drift after February`() {
        val start = LocalDate.of(2026, 1, 31)
        // Feb has 28 days in 2026 -> Feb 28
        assertEquals(
            LocalDate.of(2026, 2, 28),
            SubscriptionReminderMath.computeNextRenewalDate(start, 30, LocalDate.of(2026, 2, 1))
        )
        // March restores cleanly to March 31 instead of drifting to March 28!
        assertEquals(
            LocalDate.of(2026, 3, 31),
            SubscriptionReminderMath.computeNextRenewalDate(start, 30, LocalDate.of(2026, 3, 1))
        )
    }

    @Test
    fun `weekly subscription catches up all missed cycles when offline`() {
        val sub = RecurringExpenseEntity(
            id = 3L,
            title = "Cloud Weekly",
            amountMinorUnits = 5_000L,
            currencyCode = "TZS",
            category = "Bills",
            dayOfMonth = 1,
            billingCycleDays = 7,
            startDateIso = "2026-12-01",
            nextRenewalDateIso = "2026-12-08",
            lastLoggedMonthIso = "2026-12-01"
        )
        // Re-opened on Dec 22 -> missed Dec 8, Dec 15, and Dec 22 (3 weekly cycles)
        val outcome = SubscriptionReminderMath.evaluate(sub, LocalDate.of(2026, 12, 22))
        assertEquals(listOf("2026-12-08", "2026-12-15", "2026-12-22"), outcome.autoLogDatesIso)
        assertEquals("2026-12-29", outcome.updatedEntity.nextRenewalDateIso)
    }
}
