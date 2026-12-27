package org.commitmentblocker.persistence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFocusConfigTest {

    @Test
    fun `defaults are a 25 minute timer with 5 and 15 minute pomodoro breaks`() {
        val config = WidgetFocusConfig()
        assertEquals(WidgetFocusConfig.MODE_TIMER, config.mode)
        assertEquals(25, config.timerMinutes)
        assertEquals(25, config.pomodoroMinutes)
        assertEquals(5, config.shortBreakMinutes)
        assertEquals(15, config.longBreakMinutes)
    }

    @Test
    fun `mode cycles Timer then Pomodoro then Stopwatch then back`() {
        assertEquals(WidgetFocusConfig.MODE_POMODORO, WidgetFocusConfig.nextMode(WidgetFocusConfig.MODE_TIMER))
        assertEquals(WidgetFocusConfig.MODE_STOPWATCH, WidgetFocusConfig.nextMode(WidgetFocusConfig.MODE_POMODORO))
        assertEquals(WidgetFocusConfig.MODE_TIMER, WidgetFocusConfig.nextMode(WidgetFocusConfig.MODE_STOPWATCH))
    }

    @Test
    fun `unknown or missing modes fall back to the timer`() {
        assertEquals(WidgetFocusConfig.MODE_TIMER, WidgetFocusConfig.sanitizeMode(null))
        assertEquals(WidgetFocusConfig.MODE_TIMER, WidgetFocusConfig.sanitizeMode("Hyperfocus"))
        assertEquals(WidgetFocusConfig.MODE_POMODORO, WidgetFocusConfig.nextMode("garbage"))
    }

    @Test
    fun `minutes for the selected mode`() {
        val config = WidgetFocusConfig(timerMinutes = 45, pomodoroMinutes = 30)
        assertEquals(45, config.copy(mode = WidgetFocusConfig.MODE_TIMER).minutesForMode)
        assertEquals(30, config.copy(mode = WidgetFocusConfig.MODE_POMODORO).minutesForMode)
        assertEquals(0, config.copy(mode = WidgetFocusConfig.MODE_STOPWATCH).minutesForMode)
    }

    @Test
    fun `stored values are clamped to sane ranges`() {
        val config = WidgetFocusConfig.sanitized(
            mode = "Pomodoro",
            timerMinutes = 0,
            pomodoroMinutes = 9_999,
            shortBreakMinutes = 0,
            longBreakMinutes = 500
        )
        assertEquals(WidgetFocusConfig.MIN_MINUTES, config.timerMinutes)
        assertEquals(WidgetFocusConfig.MAX_MINUTES, config.pomodoroMinutes)
        assertEquals(1, config.shortBreakMinutes)
        assertEquals(45, config.longBreakMinutes)
    }

    @Test
    fun `missing stored values use the defaults`() {
        val config = WidgetFocusConfig.sanitized(null, null, null, null, null)
        assertEquals(WidgetFocusConfig(), config)
    }
}

class WidgetRefreshSignalTest {

    @Test
    fun `first refresh is always allowed`() {
        assertTrue(WidgetRefreshSignal.shouldSend(lastSentMs = 0L, nowMs = 1_000L, minIntervalMs = 60_000L))
    }

    @Test
    fun `refreshes inside the interval are throttled`() {
        assertFalse(WidgetRefreshSignal.shouldSend(lastSentMs = 100_000L, nowMs = 130_000L, minIntervalMs = 60_000L))
    }

    @Test
    fun `refresh is allowed once the interval has passed`() {
        assertTrue(WidgetRefreshSignal.shouldSend(lastSentMs = 100_000L, nowMs = 160_000L, minIntervalMs = 60_000L))
    }

    @Test
    fun `a wall clock that moved backwards does not freeze refreshes`() {
        assertTrue(WidgetRefreshSignal.shouldSend(lastSentMs = 500_000L, nowMs = 100_000L, minIntervalMs = 60_000L))
    }
}
