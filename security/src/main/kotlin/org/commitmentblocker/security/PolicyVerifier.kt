package org.commitmentblocker.security

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import org.commitmentblocker.commitment.CapabilityCheckId
import org.commitmentblocker.commitment.CapabilityCheckResult
import org.commitmentblocker.commitment.ValidationReport
import javax.inject.Inject
import javax.inject.Singleton

data class DeviceProtectionStatus(
    val isDeviceOwner: Boolean,
    val isAdminActive: Boolean,
    val isSelfUninstallBlocked: Boolean,
    val isUsageStatsGranted: Boolean,
    val isAccessibilityEnabled: Boolean,
    val adminComponentName: String
) {
    /**
     * Never reports strong protection unless Android confirms Device Owner,
     * active admin, uninstall block, and usage stats access.
     */
    val isFullEnforcementConfirmed: Boolean
        get() = isDeviceOwner && isAdminActive && isSelfUninstallBlocked && isUsageStatsGranted
}

/**
 * Verifies real Android system state for Device Owner privileges,
 * policy availability, package suspension eligibility, usage access,
 * storage health, and reboot recovery configuration.
 */
@Singleton
class PolicyVerifier @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dpm: DevicePolicyManager
        get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    fun adminComponent(): ComponentName =
        ComponentName(context.packageName, DEVICE_ADMIN_RECEIVER_CLASS)

    fun isDeviceOwner(): Boolean =
        try {
            dpm.isDeviceOwnerApp(context.packageName)
        } catch (_: Exception) {
            false
        }

    fun isAdminActive(): Boolean =
        try {
            dpm.isAdminActive(adminComponent())
        } catch (_: Exception) {
            false
        }

    fun isSelfUninstallBlocked(): Boolean =
        try {
            if (!isDeviceOwner()) false else dpm.isUninstallBlocked(adminComponent(), context.packageName)
        } catch (_: Exception) {
            false
        }

    fun isUsageStatsPermissionGranted(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isPackageEligibleForSuspension(packageName: String): Pair<Boolean, String?> {
        if (packageName.isBlank()) return false to "Empty package name."
        if (packageName == context.packageName) return false to "Commitment Blocker cannot suspend itself."
        if (packageName in PROTECTED_SYSTEM_PACKAGES) {
            return false to "$packageName is an essential system package and cannot be suspended."
        }

        val pm = context.packageManager
        val appInfo = try {
            pm.getApplicationInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return false to "$packageName is not installed on this device."
        }

        if (isDefaultLauncher(pm, packageName)) {
            return false to "$packageName is the active home launcher and must remain accessible."
        }
        if (isDefaultDialerOrEmergency(pm, packageName)) {
            return false to "$packageName handles phone or emergency calling and must remain accessible."
        }

        // Verify the package actually has a launchable activity
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            return false to "$packageName has no user-launchable activity."
        }

        // System core UID (android.uid.system = 1000) cannot be safely suspended
        if (appInfo.uid == Process.SYSTEM_UID) {
            return false to "$packageName runs under SYSTEM_UID and cannot be suspended by Android."
        }

        return true to null
    }

    private fun isDefaultLauncher(pm: PackageManager, packageName: String): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == packageName
    }

    private fun isDefaultDialerOrEmergency(pm: PackageManager, packageName: String): Boolean {
        val dialIntent = Intent(Intent.ACTION_DIAL)
        val resolved = pm.resolveActivity(dialIntent, PackageManager.MATCH_DEFAULT_ONLY)
        if (resolved?.activityInfo?.packageName == packageName) return true
        return packageName.contains("dialer", ignoreCase = true) ||
            packageName.contains("telecom", ignoreCase = true) ||
            packageName.contains("emergency", ignoreCase = true)
    }

    fun getProtectionStatus(isAccessibilityEnabled: Boolean = false): DeviceProtectionStatus =
        DeviceProtectionStatus(
            isDeviceOwner = isDeviceOwner(),
            isAdminActive = isAdminActive(),
            isSelfUninstallBlocked = isSelfUninstallBlocked(),
            isUsageStatsGranted = isUsageStatsPermissionGranted(),
            isAccessibilityEnabled = isAccessibilityEnabled,
            adminComponentName = adminComponent().flattenToShortString()
        )

    fun runPreActivationValidation(
        selectedPackages: List<String>,
        storageOperational: Boolean,
        rebootRecoveryConfigured: Boolean
    ): ValidationReport {
        val deviceOwner = isDeviceOwner()
        val adminActive = isAdminActive()
        val usageGranted = isUsageStatsPermissionGranted()

        val ineligible = selectedPackages.mapNotNull { pkg ->
            val (eligible, reason) = isPackageEligibleForSuspension(pkg)
            if (!eligible) "$pkg: ${reason ?: "Not eligible"}" else null
        }

        val checks = listOf(
            CapabilityCheckResult(
                id = CapabilityCheckId.DEVICE_OWNER_ACTIVE,
                passed = deviceOwner,
                summary = if (deviceOwner) "Device Owner privileges verified" else "Device Owner not active",
                failureReason = if (deviceOwner) null else
                    "Device Owner mode is not active. Provision this app via ADB (dpm set-device-owner ${adminComponent().flattenToShortString()}) before activating a commitment."
            ),
            CapabilityCheckResult(
                id = CapabilityCheckId.DEVICE_POLICIES_AVAILABLE,
                passed = deviceOwner && adminActive,
                summary = if (deviceOwner && adminActive) "DevicePolicyManager policies confirmed" else "Device admin policies unavailable",
                failureReason = if (deviceOwner && adminActive) null else
                    "DeviceAdminReceiver is not active or Device Owner policy calls are unavailable."
            ),
            CapabilityCheckResult(
                id = CapabilityCheckId.PACKAGES_ELIGIBLE_FOR_SUSPENSION,
                passed = selectedPackages.isNotEmpty() && ineligible.isEmpty(),
                summary = if (selectedPackages.isNotEmpty() && ineligible.isEmpty()) {
                    "All ${selectedPackages.size} selected apps eligible for suspension"
                } else {
                    "One or more selected apps cannot be suspended"
                },
                failureReason = when {
                    selectedPackages.isEmpty() -> "No applications selected."
                    ineligible.isNotEmpty() -> "Ineligible packages: ${ineligible.joinToString("; ")}"
                    else -> null
                }
            ),
            CapabilityCheckResult(
                id = CapabilityCheckId.USAGE_MONITORING_OPERATIONAL,
                passed = usageGranted,
                summary = if (usageGranted) "Usage Access permission granted" else "Usage Access permission missing",
                failureReason = if (usageGranted) null else
                    "Usage Access (PACKAGE_USAGE_STATS) is not granted. Enable Usage Access in Android Settings."
            ),
            CapabilityCheckResult(
                id = CapabilityCheckId.PERSISTENT_STORAGE_OPERATIONAL,
                passed = storageOperational,
                summary = if (storageOperational) "Local database & Keystore operational" else "Persistent storage check failed",
                failureReason = if (storageOperational) null else
                    "Could not verify transactional Room database or Android Keystore integrity."
            ),
            CapabilityCheckResult(
                id = CapabilityCheckId.RECOVERY_AND_REBOOT_CONFIGURED,
                passed = rebootRecoveryConfigured,
                summary = if (rebootRecoveryConfigured) "Boot receiver & reconciliation worker ready" else "Reboot recovery not configured",
                failureReason = if (rebootRecoveryConfigured) null else
                    "Boot and reconciliation components are not enabled."
            )
        )

        return ValidationReport(checks)
    }

    companion object {
        const val DEVICE_ADMIN_RECEIVER_CLASS =
            "org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver"

        val PROTECTED_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.settings",
            "com.android.systemui",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.emergency",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller"
        )
    }
}
