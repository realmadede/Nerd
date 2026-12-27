package org.commitmentblocker.commitment

import java.time.Instant
import java.time.ZoneId

/**
 * A daily "Bedtime Lock" window, stored as minutes after local midnight so it can wrap past midnight
 * (e.g. 21:00 → 06:00). Fixed for the life of the commitment it was created with.
 */
data class BedtimeConfig(val startMinutes: Int, val endMinutes: Int) {

    val durationMinutes: Int
        get() = if (endMinutes > startMinutes) endMinutes - startMinutes else MINUTES_PER_DAY - startMinutes + endMinutes

    fun toWindow(): ShieldTimeWindow = ShieldTimeWindow(
        label = LABEL,
        startHour = startMinutes / 60,
        startMinute = startMinutes % 60,
        endHour = endMinutes / 60,
        endMinute = endMinutes % 60
    )

    fun formattedRange(): String = toWindow().formattedRange()

    enum class Validation { OK, OUT_OF_RANGE, TOO_SHORT, TOO_LONG }

    companion object {
        const val LABEL = "Bedtime"
        const val MINUTES_PER_DAY = 24 * 60

        /** Shorter than this is pointless; longer than [MAX_DURATION_MINUTES] could lock the phone almost all day. */
        const val MIN_DURATION_MINUTES = 60
        const val MAX_DURATION_MINUTES = 12 * 60

        fun validate(startMinutes: Int, endMinutes: Int): Validation {
            if (startMinutes !in 0 until MINUTES_PER_DAY || endMinutes !in 0 until MINUTES_PER_DAY) {
                return Validation.OUT_OF_RANGE
            }
            val duration = BedtimeConfig(startMinutes, endMinutes).durationMinutes
            return when {
                startMinutes == endMinutes -> Validation.TOO_SHORT
                duration < MIN_DURATION_MINUTES -> Validation.TOO_SHORT
                duration > MAX_DURATION_MINUTES -> Validation.TOO_LONG
                else -> Validation.OK
            }
        }

        /** Returns null when the window is not acceptable. */
        fun create(startMinutes: Int, endMinutes: Int): BedtimeConfig? =
            if (validate(startMinutes, endMinutes) == Validation.OK) BedtimeConfig(startMinutes, endMinutes) else null

        fun formatMinutes(minutesOfDay: Int): String =
            "%02d:%02d".format(Math.floorMod(minutesOfDay, MINUTES_PER_DAY) / 60, Math.floorMod(minutesOfDay, MINUTES_PER_DAY) % 60)
    }
}

/** Snapshot shown in the UI. */
data class BedtimeStatus(
    val config: BedtimeConfig,
    val insideWindow: Boolean,
    /** Minutes until the lock starts (outside window) or ends (inside window). */
    val minutesUntilChange: Int,
    val adminActive: Boolean
)

enum class BedtimeDecision {
    LOCK, NO_BEDTIME, OUTSIDE_WINDOW, ADMIN_INACTIVE, CALL_IN_PROGRESS, KEYGUARD_SHOWING, EXEMPT_APP, COOLDOWN
}

object BedtimeLockPolicy {

    /** Never lock twice within this interval (prevents a lock/wake loop). */
    const val MIN_RELOCK_INTERVAL_MS = 2_000L

    /**
     * Apps that must stay usable during Bedtime so the phone can't make you miss a call or an alarm:
     * dialer / in-call UI / emergency, and the common clock apps. More are added at runtime from
     * the system's default dialer and alarm handlers.
     */
    val ALWAYS_EXEMPT_PACKAGES: Set<String> = setOf(
        "com.android.emergency",
        "com.android.server.telecom",
        "com.android.phone",
        "com.android.dialer",
        "com.android.incallui",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.google.android.deskclock",
        "com.android.deskclock",
        "com.sec.android.app.clockpackage"
    )

    fun isInsideWindow(config: BedtimeConfig, trustedNowEpochMs: Long, timezoneId: String): Boolean =
        ScheduleEvaluator.isInsideWindow(config.toWindow(), trustedNowEpochMs, timezoneId)

    /** Whole minutes until the window next starts (if outside) or ends (if inside). Always in 1..1440. */
    fun minutesUntilChange(config: BedtimeConfig, trustedNowEpochMs: Long, timezoneId: String): Int {
        val zoned = Instant.ofEpochMilli(trustedNowEpochMs).atZone(ZoneId.of(timezoneId))
        val nowMinutes = zoned.hour * 60 + zoned.minute
        val inside = isInsideWindow(config, trustedNowEpochMs, timezoneId)
        val target = if (inside) config.endMinutes else config.startMinutes
        val delta = Math.floorMod(target - nowMinutes, BedtimeConfig.MINUTES_PER_DAY)
        return if (delta == 0) BedtimeConfig.MINUTES_PER_DAY else delta
    }

    fun status(config: BedtimeConfig, trustedNowEpochMs: Long, timezoneId: String, adminActive: Boolean): BedtimeStatus =
        BedtimeStatus(
            config = config,
            insideWindow = isInsideWindow(config, trustedNowEpochMs, timezoneId),
            minutesUntilChange = minutesUntilChange(config, trustedNowEpochMs, timezoneId),
            adminActive = adminActive
        )

    fun decide(
        config: BedtimeConfig?,
        trustedNowEpochMs: Long,
        timezoneId: String,
        adminActive: Boolean,
        callOrRingtoneActive: Boolean,
        /**
         * A secure lock screen (PIN / pattern / biometric) is currently showing. The PIN already gates use of
         * the phone, so we don't lock over it: that keeps "Emergency call" and alarm dismissal reachable.
         * The lock fires as soon as the phone is actually unlocked (ACTION_USER_PRESENT).
         */
        secureKeyguardShowing: Boolean,
        foregroundPackage: String?,
        exemptPackages: Set<String>,
        msSinceLastLock: Long
    ): BedtimeDecision {
        if (config == null) return BedtimeDecision.NO_BEDTIME
        if (!isInsideWindow(config, trustedNowEpochMs, timezoneId)) return BedtimeDecision.OUTSIDE_WINDOW
        if (!adminActive) return BedtimeDecision.ADMIN_INACTIVE
        if (callOrRingtoneActive) return BedtimeDecision.CALL_IN_PROGRESS
        if (secureKeyguardShowing) return BedtimeDecision.KEYGUARD_SHOWING
        if (foregroundPackage != null && foregroundPackage in exemptPackages) return BedtimeDecision.EXEMPT_APP
        if (msSinceLastLock in 0 until MIN_RELOCK_INTERVAL_MS) return BedtimeDecision.COOLDOWN
        return BedtimeDecision.LOCK
    }
}

/**
 * Decides whether a Settings / package-installer screen is one of the pages that would let someone
 * escape an active commitment: Nerd's App info (Force stop, Uninstall, Clear data), the Device admin
 * apps screen (Deactivate), Nerd's accessibility page, or an uninstall confirmation for Nerd.
 *
 * Deliberately conservative: it only fires when the screen shows Nerd's own name AND an action word,
 * so the rest of Settings stays fully usable.
 */
object SettingsGuardPolicy {

    val GUARDED_PACKAGES: Set<String> = setOf(
        "com.android.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.securitycenter",
        "com.miui.packageinstaller",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.huawei.systemmanager"
    )

    /**
     * English fallbacks; the service adds the Settings app's own localized strings on top.
     * Note: "device admin" is deliberately NOT a term, or the screen where Nerd's admin is (re)activated
     * would be blocked too; only "Deactivate" is.
     */
    val DEFAULT_DANGER_TERMS: List<String> = listOf(
        "force stop",
        "uninstall",
        "deactivate",
        "clear data",
        "clear storage",
        "disable",
        "turn off",
        "permit usage access",
        "allow notification access"
    )

    /**
     * Phrases that identify Android's Device Admin *activation* prompt (where Android 9+ also shows
     * an "Uninstall app" button alongside "Activate this device admin app"). When the screen is an
     * activation prompt with no deactivation/force-stop/clear-data actions, we must NOT block it so
     * users can re-enable a lapsed Device Admin during an active commitment.
     */
    val DEFAULT_ACTIVATION_TERMS: List<String> = listOf(
        "activate this device admin",
        "activate device admin"
    )

    private val NON_ACTIVATION_DANGER_TERMS: List<String> = listOf(
        "force stop",
        "deactivate",
        "clear data",
        "clear storage",
        "disable",
        "turn off"
    )

    fun shouldBlock(
        packageName: String,
        visibleTexts: Collection<String>,
        appLabel: String,
        extraDangerTerms: Collection<String> = emptyList(),
        extraActivationTerms: Collection<String> = emptyList()
    ): Boolean = shouldBlock(
        packageName = packageName,
        visibleTexts = visibleTexts,
        appLabels = listOf(appLabel),
        extraDangerTerms = extraDangerTerms,
        extraActivationTerms = extraActivationTerms
    )

    fun shouldBlock(
        packageName: String,
        visibleTexts: Collection<String>,
        appLabels: Collection<String>,
        extraDangerTerms: Collection<String> = emptyList(),
        extraActivationTerms: Collection<String> = emptyList(),
        extraUninstallTerms: Collection<String> = emptyList()
    ): Boolean {
        if (packageName !in GUARDED_PACKAGES) return false
        val labels = appLabels.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        if (labels.isEmpty()) return false

        val texts = visibleTexts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (texts.isEmpty()) return false

        val matchesAnyLabel = labels.any { label ->
            val labelPattern = Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(label) + "($|[^\\p{L}\\p{N}])")
            texts.any { labelPattern.containsMatchIn(it) }
        }
        if (!matchesAnyLabel) return false

        val activationTerms = (DEFAULT_ACTIVATION_TERMS + extraActivationTerms.map { it.trim().lowercase() })
            .filter { it.length >= 4 || (it.length >= 2 && it.any { c -> c.code > 0x2E7F }) }
            .distinct()
        val isActivationScreen = texts.any { text -> activationTerms.any { term -> containsTerm(text, term) } }

        val useLabelTerms = labels.map { "use $it" }
        val normalizedExtra = extraDangerTerms.map { it.trim().lowercase() }
        val normalizedUninstall = extraUninstallTerms.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val baseTerms = if (isActivationScreen) {
            // Allow Android 9+'s DeviceAdminAdd activation prompt (which shows localized "Uninstall app"
            // next to "Activate this device admin app") across ALL languages, while still blocking
            // deactivate/force-stop/clear-data.
            NON_ACTIVATION_DANGER_TERMS + normalizedExtra.filterNot { term ->
                term.contains("uninstall") || term in normalizedUninstall
            }
        } else {
            DEFAULT_DANGER_TERMS + normalizedExtra + useLabelTerms
        }

        val terms = baseTerms
            // Very short terms would match everything; two characters are fine in space-less scripts.
            .filter { it.length >= 3 || (it.length >= 2 && it.any { c -> c.code > 0x2E7F }) }
            .distinct()
        return texts.any { text -> terms.any { term -> containsTerm(text, term) } }
    }

    /**
     * Whole-word match, so a filter chip such as "Disabled apps" is not mistaken for "Disable". Terms
     * written in scripts without spaces (Chinese, Japanese…) are matched as plain substrings.
     */
    private fun containsTerm(text: String, term: String): Boolean {
        if (term.any { it.code > 0x2E7F }) return text.contains(term)
        return Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(term) + "($|[^\\p{L}\\p{N}])").containsMatchIn(text)
    }
}
