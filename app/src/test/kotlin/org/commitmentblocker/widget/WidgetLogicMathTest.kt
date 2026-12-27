package org.commitmentblocker.widget

import org.commitmentblocker.persistence.ActiveFocusSnapshot
import org.commitmentblocker.persistence.WidgetFocusConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLogicMathTest {

    // ------------------------------------------------------------------ countdown / stopwatch bases

    @Test
    fun `countdown base returns elapsedRealtime plus remaining ms when active and in future`() {
        val base = WidgetLogicMath.computeCountdownBaseElapsedMs(
            focusActive = true,
            focusEndWallMs = 1_000_000L + 25 * 60_000L,
            nowWallMs = 1_000_000L,
            nowElapsedMs = 500_000L
        )
        assertEquals(500_000L + 25 * 60_000L, base)
    }

    @Test
    fun `countdown base returns null when inactive, stopwatch, or expired`() {
        assertNull(
            WidgetLogicMath.computeCountdownBaseElapsedMs(
                focusActive = false,
                focusEndWallMs = 2_000_000L,
                nowWallMs = 1_000_000L,
                nowElapsedMs = 500_000L
            )
        )
        assertNull(
            WidgetLogicMath.computeCountdownBaseElapsedMs(
                focusActive = true,
                focusEndWallMs = 0L,
                nowWallMs = 1_000_000L,
                nowElapsedMs = 500_000L
            )
        )
        assertNull(
            WidgetLogicMath.computeCountdownBaseElapsedMs(
                focusActive = true,
                focusEndWallMs = 999_000L,
                nowWallMs = 1_000_000L,
                nowElapsedMs = 500_000L
            )
        )
    }

    @Test
    fun `countdown base from remaining seconds ends in the future`() {
        assertEquals(500_000L + 90_000L, WidgetLogicMath.countdownBaseElapsedMs(90, 500_000L))
        // Never in the past, even for a bogus negative value.
        assertEquals(500_000L, WidgetLogicMath.countdownBaseElapsedMs(-5, 500_000L))
    }

    @Test
    fun `stopwatch base is in the past by the elapsed time so the chronometer counts up from it`() {
        assertEquals(500_000L - 75_000L, WidgetLogicMath.stopwatchBaseElapsedMs(75, 500_000L))
        assertEquals(500_000L, WidgetLogicMath.stopwatchBaseElapsedMs(-1, 500_000L))
    }

    // ------------------------------------------------------------------ shield numbering (parity with the app)

    @Test
    fun `day number matches the Shield tab - elapsed plus one, capped at the total`() {
        // The app screenshot: 25 days left of 30 => 5 full days elapsed => "Day 6 of 30".
        assertEquals(6, WidgetLogicMath.shieldDayNumber(elapsedDays = 5, totalDays = 30))
        assertEquals(1, WidgetLogicMath.shieldDayNumber(elapsedDays = 0, totalDays = 30))
        assertEquals(30, WidgetLogicMath.shieldDayNumber(elapsedDays = 29, totalDays = 30))
        // Past the end is capped, never "Day 31 of 30".
        assertEquals(30, WidgetLogicMath.shieldDayNumber(elapsedDays = 45, totalDays = 30))
        // Defensive: bogus totals.
        assertEquals(1, WidgetLogicMath.shieldDayNumber(elapsedDays = 3, totalDays = 0))
    }

    @Test
    fun `progress matches the Shield tab meter`() {
        assertEquals(6f / 30f, WidgetLogicMath.shieldProgress(5, 30), 0.0001f)
        assertEquals(1f, WidgetLogicMath.shieldProgress(29, 30), 0.0001f)
        assertEquals(1f, WidgetLogicMath.shieldProgress(100, 30), 0.0001f)
        assertEquals(0f, WidgetLogicMath.shieldProgress(-5, 30), 0.0001f)
    }

    @Test
    fun `remaining days count full future days so Day N of M plus remainingDays equals M`() {
        val day = 86_400_000L
        assertEquals(24, WidgetLogicMath.remainingDays(24 * day + 1_000L))
        assertEquals(25, WidgetLogicMath.remainingDays(25 * day))
        assertEquals(0, WidgetLogicMath.remainingDays(1L))
        assertEquals(0, WidgetLogicMath.remainingDays(0L))
        assertEquals(0, WidgetLogicMath.remainingDays(-10L))
    }

    // ------------------------------------------------------------------ formatting

    @Test
    fun `focus minutes format`() {
        assertEquals("0m", WidgetLogicMath.formatFocusMinutes(0))
        assertEquals("45m", WidgetLogicMath.formatFocusMinutes(45))
        assertEquals("1h", WidgetLogicMath.formatFocusMinutes(60))
        assertEquals("1h 5m", WidgetLogicMath.formatFocusMinutes(65))
        assertEquals("0m", WidgetLogicMath.formatFocusMinutes(-3))
    }

    @Test
    fun `reset duration format never shows zero minutes`() {
        assertEquals("1m", WidgetLogicMath.formatDuration(0))
        assertEquals("45m", WidgetLogicMath.formatDuration(45))
        assertEquals("1h 12m", WidgetLogicMath.formatDuration(72))
    }

    @Test
    fun `minutes until a target is floored and never negative`() {
        assertEquals(72, WidgetLogicMath.minutesUntil(targetEpochMs = 72 * 60_000L + 30_000L, nowEpochMs = 0L))
        assertEquals(0, WidgetLogicMath.minutesUntil(targetEpochMs = 1_000L, nowEpochMs = 5_000L))
    }

    @Test
    fun `progress percent is clamped`() {
        assertEquals(44, WidgetLogicMath.progressPercent(20, 45))
        assertEquals(100, WidgetLogicMath.progressPercent(90, 45))
        assertEquals(0, WidgetLogicMath.progressPercent(10, 0))
    }

    @Test
    fun `fallback label skips generic package segments`() {
        assertEquals("Instagram", WidgetLogicMath.fallbackLabel("com.instagram.android"))
        assertEquals("Youtube", WidgetLogicMath.fallbackLabel("com.google.android.youtube"))
        assertEquals("Musically", WidgetLogicMath.fallbackLabel("com.zhiliaoapp.musically"))
        assertEquals("Single", WidgetLogicMath.fallbackLabel("single"))
        // Nothing but generic segments: still returns something readable instead of blank.
        assertEquals("Android", WidgetLogicMath.fallbackLabel("android"))
    }

    // ------------------------------------------------------------------ app ordering

    private fun app(label: String, used: Int, limit: Int, reached: Boolean = false) =
        WidgetAppUsage("pkg.$label", label, used, limit, reached)

    @Test
    fun `locked apps come first, then the closest to their limit`() {
        val ordered = WidgetLogicMath.orderApps(
            listOf(
                app("YouTube", 0, 45),
                app("Instagram", 40, 45),
                app("TikTok", 45, 45, reached = true),
                app("Reddit", 10, 45)
            )
        ).map { it.label }

        assertEquals(listOf("TikTok", "Instagram", "Reddit", "YouTube"), ordered)
    }

    @Test
    fun `equal usage falls back to alphabetical`() {
        val ordered = WidgetLogicMath.orderApps(listOf(app("b", 0, 45), app("A", 0, 45))).map { it.label }
        assertEquals(listOf("A", "b"), ordered)
    }

    // ------------------------------------------------------------------ sizing

    @Test
    fun `layout kinds follow the size breakpoints`() {
        assertEquals(WidgetLayoutKind.COMPACT, WidgetSizing.layoutKindFor(320, 60))   // 4x1
        assertEquals(WidgetLayoutKind.COMPACT, WidgetSizing.layoutKindFor(200, 200))  // narrow
        assertEquals(WidgetLayoutKind.STANDARD, WidgetSizing.layoutKindFor(320, 130)) // 4x2
        assertEquals(WidgetLayoutKind.EXPANDED, WidgetSizing.layoutKindFor(320, 220)) // 4x3
        assertEquals(WidgetLayoutKind.TALL, WidgetSizing.layoutKindFor(320, 280))     // 4x4
    }

    @Test
    fun `breakpoints switch exactly at the documented heights`() {
        assertEquals(WidgetLayoutKind.COMPACT, WidgetSizing.layoutKindFor(320, WidgetSizing.STANDARD_MIN_HEIGHT_DP - 1))
        assertEquals(WidgetLayoutKind.STANDARD, WidgetSizing.layoutKindFor(320, WidgetSizing.STANDARD_MIN_HEIGHT_DP))
        assertEquals(WidgetLayoutKind.STANDARD, WidgetSizing.layoutKindFor(320, WidgetSizing.EXPANDED_MIN_HEIGHT_DP - 1))
        assertEquals(WidgetLayoutKind.EXPANDED, WidgetSizing.layoutKindFor(320, WidgetSizing.EXPANDED_MIN_HEIGHT_DP))
        assertEquals(WidgetLayoutKind.EXPANDED, WidgetSizing.layoutKindFor(320, WidgetSizing.TALL_MIN_HEIGHT_DP - 1))
        assertEquals(WidgetLayoutKind.TALL, WidgetSizing.layoutKindFor(320, WidgetSizing.TALL_MIN_HEIGHT_DP))
        // Too narrow for the standard layout no matter how tall.
        assertEquals(WidgetLayoutKind.COMPACT, WidgetSizing.layoutKindFor(WidgetSizing.STANDARD_MIN_WIDTH_DP - 1, 400))
    }

    @Test
    fun `expanded layouts expose app rows and the others do not`() {
        assertEquals(0, WidgetLayoutKind.COMPACT.appSlots)
        assertEquals(0, WidgetLayoutKind.STANDARD.appSlots)
        assertEquals(2, WidgetLayoutKind.EXPANDED.appSlots)
        assertEquals(2, WidgetLayoutKind.TALL.appSlots)
    }

    @Test
    fun `charts follow the layout kind`() {
        assertFalse(WidgetLayoutKind.COMPACT.showsSparkline)
        assertTrue(WidgetLayoutKind.STANDARD.showsSparkline)
        assertTrue(WidgetLayoutKind.EXPANDED.showsSparkline)
        assertFalse(WidgetLayoutKind.EXPANDED.showsAnalysis)
        // TALL swaps the sparkline for the full analysis panel.
        assertFalse(WidgetLayoutKind.TALL.showsSparkline)
        assertTrue(WidgetLayoutKind.TALL.showsAnalysis)
    }

    @Test
    fun `layout content heights fit their breakpoints`() {
        // Content heights (dp) MEASURED by rendering the real layouts (Robolectric, 392dp wide, full data).
        // If a layout changes, re-measure and update both these numbers and the breakpoints.
        val compactContent = 44.0
        val standardContent = 109.5
        val expandedContent = 208.7
        val tallContent = 276.7
        assertTrue(compactContent <= WidgetSizing.COMPACT_MIN_HEIGHT_DP)
        assertTrue(standardContent < WidgetSizing.STANDARD_MIN_HEIGHT_DP)
        assertTrue(expandedContent < WidgetSizing.EXPANDED_MIN_HEIGHT_DP)
        assertTrue(tallContent < WidgetSizing.TALL_MIN_HEIGHT_DP)
    }

    // ------------------------------------------------------------------ trend series

    @Test
    fun `score trend replaces today with the live score and caps at seven points`() {
        assertEquals(listOf(40, 50, 60), WidgetLogicMath.scoreTrendSeries(listOf(40, 50), 60))
        assertEquals(listOf(60), WidgetLogicMath.scoreTrendSeries(emptyList(), 60))
        val ten = (1..10).toList()
        val series = WidgetLogicMath.scoreTrendSeries(ten, 99)
        assertEquals(7, series.size)
        assertEquals(listOf(5, 6, 7, 8, 9, 10, 99), series)
        assertEquals(listOf(0, 100), WidgetLogicMath.scoreTrendSeries(listOf(-5), 150))
    }

    @Test
    fun `a trend needs two points and some signal`() {
        assertFalse(WidgetLogicMath.hasTrend(emptyList()))
        assertFalse(WidgetLogicMath.hasTrend(listOf(70)))
        assertFalse(WidgetLogicMath.hasTrend(listOf(0, 0, 0)))
        assertTrue(WidgetLogicMath.hasTrend(listOf(0, 40)))
    }

    @Test
    fun `history length is capped by the commitment age`() {
        assertEquals(7, WidgetLogicMath.historyDayCount(null))
        assertEquals(1, WidgetLogicMath.historyDayCount(0))   // first day: only today
        assertEquals(3, WidgetLogicMath.historyDayCount(2))
        assertEquals(7, WidgetLogicMath.historyDayCount(40))
        assertEquals(1, WidgetLogicMath.historyDayCount(-3))
    }

    @Test
    fun `slope formatting is signed with one decimal and never negative zero`() {
        assertEquals("+2.4", WidgetLogicMath.formatSlope(2.4))
        assertEquals("-1.0", WidgetLogicMath.formatSlope(-1.04))
        assertEquals("0.0", WidgetLogicMath.formatSlope(0.0))
        assertEquals("0.0", WidgetLogicMath.formatSlope(-0.04))
        assertEquals("+0.1", WidgetLogicMath.formatSlope(0.06))
    }

    @Test
    fun `snapshot exposes a trend summary only when there is a trend`() {
        assertNull(NerdWidgetSnapshot().trendSummary)
        val snap = NerdWidgetSnapshot(scoreTrend = listOf(50, 55, 60, 65))
        assertTrue(snap.hasTrend)
        assertEquals(5.0, snap.trendSummary!!.slopePerStep, 1e-9)
    }

    // ------------------------------------------------------------------ presentation decisions

    private val shield = NerdWidgetSnapshot(
        shieldState = ShieldState.ACTIVE,
        shieldDayNumber = 6,
        shieldTotalDays = 30,
        shieldRemainingDays = 25
    )

    @Test
    fun `idle state with an active shield shows the shield hero and green dot`() {
        assertEquals(WidgetHero.SHIELD_DAYS, shield.hero)
        assertEquals(WidgetDot.SHIELD, shield.dot)
        assertEquals(WidgetChipAction.CYCLE_MODE, shield.chipAction)
    }

    @Test
    fun `no commitment shows ready and a neutral dot`() {
        val idle = NerdWidgetSnapshot()
        assertEquals(WidgetHero.READY, idle.hero)
        assertEquals(WidgetDot.NEUTRAL, idle.dot)
        assertFalse(idle.hasActiveCommitment)
    }

    @Test
    fun `focus running shows a countdown and the focus dot, and the chip pauses focus`() {
        val running = shield.copy(focus = WidgetFocusState(active = true, mode = WidgetFocusConfig.MODE_TIMER))
        assertEquals(WidgetHero.COUNTDOWN, running.hero)
        assertEquals(WidgetDot.FOCUS, running.dot)
        assertEquals(WidgetChipAction.PAUSE_FOCUS, running.chipAction)
    }

    @Test
    fun `focus paused exposes end on the chip while the circular button resumes`() {
        val paused = shield.copy(
            focus = WidgetFocusState(
                active = true,
                isPaused = true,
                mode = WidgetFocusConfig.MODE_TIMER,
                remainingSeconds = 600
            )
        )
        assertEquals(WidgetChipAction.STOP_FOCUS, paused.chipAction)
        assertEquals("10:00", paused.focus.formattedPausedClock)
    }

    @Test
    fun `persisted snapshot fallback prevents cold-start READY flash while rejecting expired timers`() {
        val now = 1_700_000_000_000L
        val activeSnap = ActiveFocusSnapshot(
            mode = WidgetFocusConfig.MODE_TIMER,
            plannedMinutes = 25,
            shortBreakMinutes = 5,
            longBreakMinutes = 15,
            title = "Deep Focus",
            category = "",
            linkedTaskId = null,
            linkedHabitId = null,
            startedAtEpochMs = now - 60_000L,
            phaseEndEpochMs = now + 10 * 60_000L,
            isBreakPhase = false,
            pomodoroRound = 1,
            isPaused = false,
            pausedRemainingSeconds = 0,
            pausedAccumulatedMs = 0L,
            distractionAttempts = 0,
            dndActive = true
        )
        val restored = WidgetFocusState.fromPersistedSnapshot(activeSnap, now)
        assertEquals(true, restored?.active)
        assertEquals(600, restored?.remainingSeconds)

        val expiredSnap = activeSnap.copy(phaseEndEpochMs = now - 5_000L)
        assertNull(WidgetFocusState.fromPersistedSnapshot(expiredSnap, now))
    }

    @Test
    fun `stopwatch counts up`() {
        val running = shield.copy(focus = WidgetFocusState(active = true, mode = WidgetFocusConfig.MODE_STOPWATCH))
        assertEquals(WidgetHero.STOPWATCH, running.hero)
    }

    @Test
    fun `pomodoro break exposes skip break on the chip`() {
        val onBreak = shield.copy(
            focus = WidgetFocusState(active = true, mode = WidgetFocusConfig.MODE_POMODORO, isBreak = true)
        )
        val inFocus = shield.copy(
            focus = WidgetFocusState(active = true, mode = WidgetFocusConfig.MODE_POMODORO, isBreak = false)
        )
        assertEquals(WidgetChipAction.SKIP_BREAK, onBreak.chipAction)
        assertEquals(WidgetChipAction.PAUSE_FOCUS, inFocus.chipAction)
        assertEquals(WidgetHero.COUNTDOWN, onBreak.hero)
    }

    @Test
    fun `an unverified commitment never looks like an empty ready state`() {
        val unverified = NerdWidgetSnapshot(shieldState = ShieldState.UNVERIFIED)
        assertTrue(unverified.needsAttention)
        assertEquals(WidgetHero.LOCKED, unverified.hero)
        assertEquals(WidgetDot.DANGER, unverified.dot)

        val failed = NerdWidgetSnapshot(loadFailed = true)
        assertTrue(failed.needsAttention)
        assertEquals(WidgetHero.LOCKED, failed.hero)
    }

    @Test
    fun `focus takes precedence over a needs-attention shield`() {
        val both = NerdWidgetSnapshot(
            shieldState = ShieldState.UNVERIFIED,
            focus = WidgetFocusState(active = true)
        )
        assertEquals(WidgetHero.COUNTDOWN, both.hero)
        assertEquals(WidgetDot.FOCUS, both.dot)
    }

    @Test
    fun `limit reached count reflects locked apps`() {
        val snap = shield.copy(apps = listOf(app("A", 45, 45, reached = true), app("B", 1, 45)))
        assertEquals(1, snap.limitReachedCount)
    }
}
