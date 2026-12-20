package org.commitmentblocker.usage

import java.time.Instant
import java.time.ZoneId

enum class ForegroundEventType {
    ACTIVITY_RESUMED,
    ACTIVITY_PAUSED,
    SCREEN_INTERACTIVE,
    SCREEN_NON_INTERACTIVE,
    DEVICE_SHUTDOWN
}

data class ForegroundEvent(
    val packageName: String?,
    val timestampEpochMs: Long,
    val type: ForegroundEventType
)

data class AccountedSession(
    val packageName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMillis: Long,
    val localDateIso: String,
    val hourOfDay: Int
)

data class UsageAccountingResult(
    val perPackageDurationMillis: Map<String, Long>,
    val perPackageOpenCount: Map<String, Int>,
    val sessions: List<AccountedSession>,
    val activeForegroundPackageAtEnd: String?
)

/**
 * Pure, deterministic foreground usage accounting engine.
 *
 * Rules enforced:
 * - Counts ONLY active foreground time of tracked packages.
 * - Stops counting immediately when another app becomes foreground.
 * - Pauses immediately when screen turns off (SCREEN_NON_INTERACTIVE) or device shuts down.
 * - Resumes when a tracked package becomes foreground again.
 * - Handles switching directly between two tracked packages.
 * - Handles interrupted sessions at [windowEndEpochMs] when screen is still interactive.
 */
class UsageSessionAccumulator {

    fun computeUsage(
        events: List<ForegroundEvent>,
        trackedPackages: Set<String>,
        commitmentTimezoneId: String,
        windowStartEpochMs: Long,
        windowEndEpochMs: Long,
        initialForegroundPackage: String? = null,
        screenInteractiveAtEnd: Boolean = true
    ): UsageAccountingResult {
        if (windowEndEpochMs <= windowStartEpochMs || trackedPackages.isEmpty()) {
            return UsageAccountingResult(emptyMap(), emptyMap(), emptyList(), null)
        }

        val zone = ZoneId.of(commitmentTimezoneId)
        val sorted = events
            .filter { it.timestampEpochMs in windowStartEpochMs..windowEndEpochMs }
            .sortedBy { it.timestampEpochMs }

        var activePkg: String? = initialForegroundPackage?.takeIf { it in trackedPackages }
        var activeStartMs: Long? = if (activePkg != null) windowStartEpochMs else null
        var screenOn = true

        val durations = mutableMapOf<String, Long>()
        val opens = mutableMapOf<String, Int>()
        val sessions = mutableListOf<AccountedSession>()

        fun closeActiveSession(endMs: Long) {
            val pkg = activePkg ?: return
            val startMs = activeStartMs ?: return
            val clampedEnd = endMs.coerceIn(startMs, windowEndEpochMs)
            val delta = clampedEnd - startMs
            if (delta > 0L) {
                durations[pkg] = (durations[pkg] ?: 0L) + delta
                val zoned = Instant.ofEpochMilli(startMs).atZone(zone)
                sessions += AccountedSession(
                    packageName = pkg,
                    startEpochMs = startMs,
                    endEpochMs = clampedEnd,
                    durationMillis = delta,
                    localDateIso = zoned.toLocalDate().toString(),
                    hourOfDay = zoned.hour
                )
            }
            activePkg = null
            activeStartMs = null
        }

        for (event in sorted) {
            when (event.type) {
                ForegroundEventType.SCREEN_NON_INTERACTIVE,
                ForegroundEventType.DEVICE_SHUTDOWN -> {
                    closeActiveSession(event.timestampEpochMs)
                    screenOn = false
                }

                ForegroundEventType.SCREEN_INTERACTIVE -> {
                    screenOn = true
                }

                ForegroundEventType.ACTIVITY_PAUSED -> {
                    if (event.packageName != null && event.packageName == activePkg) {
                        closeActiveSession(event.timestampEpochMs)
                    }
                }

                ForegroundEventType.ACTIVITY_RESUMED -> {
                    val pkg = event.packageName
                    if (pkg != activePkg) {
                        closeActiveSession(event.timestampEpochMs)
                        if (pkg != null && pkg in trackedPackages && screenOn) {
                            activePkg = pkg
                            activeStartMs = event.timestampEpochMs
                            opens[pkg] = (opens[pkg] ?: 0) + 1
                        }
                    }
                }
            }
        }

        val stillForeground = activePkg
        if (stillForeground != null && screenInteractiveAtEnd) {
            closeActiveSession(windowEndEpochMs)
        }

        return UsageAccountingResult(
            perPackageDurationMillis = durations,
            perPackageOpenCount = opens,
            sessions = sessions,
            activeForegroundPackageAtEnd = if (screenInteractiveAtEnd) stillForeground else null
        )
    }
}
