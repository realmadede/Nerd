package org.commitmentblocker.focus

import org.commitmentblocker.ui.ActiveFocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PomodoroCycleTest {

    @Test
    fun cyclesShortBreaksAndLongBreakOnFourthRound() {
        var state = ActiveFocusState(
            isRunning = true,
            mode = "Pomodoro",
            plannedMinutes = 25,
            remainingSeconds = 25 * 60,
            isBreakPhase = false,
            pomodoroRound = 1,
            pomodoroShortBreakMinutes = 5,
            pomodoroLongBreakMinutes = 15
        )

        // Rounds 1, 2, 3 -> 5m short break -> next focus round
        for (round in 1..3) {
            state = FocusTimerService.nextPomodoroPhase(state)
            assertTrue(state.isBreakPhase)
            assertFalse(state.isLongBreak)
            assertEquals(round, state.pomodoroRound)
            assertEquals(5 * 60, state.remainingSeconds)

            state = FocusTimerService.nextPomodoroPhase(state)
            assertFalse(state.isBreakPhase)
            assertEquals(round + 1, state.pomodoroRound)
            assertEquals(25 * 60, state.remainingSeconds)
        }

        // Round 4 focus finishes -> 15m long break
        state = FocusTimerService.nextPomodoroPhase(state)
        assertTrue(state.isBreakPhase)
        assertTrue(state.isLongBreak)
        assertEquals(4, state.pomodoroRound)
        assertEquals(15 * 60, state.remainingSeconds)

        // Long break finishes -> Round 5 focus
        state = FocusTimerService.nextPomodoroPhase(state)
        assertFalse(state.isBreakPhase)
        assertEquals(5, state.pomodoroRound)
        assertEquals(25 * 60, state.remainingSeconds)
    }
}
