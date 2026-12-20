package org.commitmentblocker.usage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageSessionAccumulatorTest {

    private val accumulator = UsageSessionAccumulator()

    @Test
    fun `tracks foreground switching, pauses on screen off, and ignores untracked apps`() {
        val t0 = 1_700_000_000_000L
        val tracked = setOf("com.example.a", "com.example.b")

        val events = listOf(
            // App A opens for 10 min
            ForegroundEvent("com.example.a", t0 + 0, ForegroundEventType.ACTIVITY_RESUMED),
            // Switches directly to App B for 5 min
            ForegroundEvent("com.example.b", t0 + 600_000L, ForegroundEventType.ACTIVITY_RESUMED),
            // Screen turns off -> App B stops counting
            ForegroundEvent(null, t0 + 900_000L, ForegroundEventType.SCREEN_NON_INTERACTIVE),
            // Screen turns on 20 min later
            ForegroundEvent(null, t0 + 2_100_000L, ForegroundEventType.SCREEN_INTERACTIVE),
            // Untracked app opens -> not counted
            ForegroundEvent("com.example.untracked", t0 + 2_100_000L, ForegroundEventType.ACTIVITY_RESUMED),
            // App A resumes for 3 min, then pauses
            ForegroundEvent("com.example.a", t0 + 2_400_000L, ForegroundEventType.ACTIVITY_RESUMED),
            ForegroundEvent("com.example.a", t0 + 2_580_000L, ForegroundEventType.ACTIVITY_PAUSED)
        )

        val result = accumulator.computeUsage(
            events = events,
            trackedPackages = tracked,
            commitmentTimezoneId = "UTC",
            windowStartEpochMs = t0,
            windowEndEpochMs = t0 + 3_000_000L
        )

        assertEquals(780_000L, result.perPackageDurationMillis["com.example.a"]) // 10m + 3m = 13m
        assertEquals(300_000L, result.perPackageDurationMillis["com.example.b"]) // 5m
        assertNull(result.perPackageDurationMillis["com.example.untracked"])
        assertEquals(2, result.perPackageOpenCount["com.example.a"])
        assertEquals(1, result.perPackageOpenCount["com.example.b"])
    }
}
