package org.commitmentblocker.enforcement

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.UserManager
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

data class PolicyActionResult(
    val succeeded: Boolean,
    val verifiedBySystem: Boolean,
    val message: String
)

interface PackagePolicyController {
    fun isDeviceOwner(): Boolean
    fun setSelfUninstallBlocked(blocked: Boolean): PolicyActionResult
    fun setPackageUninstallBlocked(packageName: String, blocked: Boolean): PolicyActionResult
    fun suspendPackage(packageName: String): PolicyActionResult
    fun unsuspendPackage(packageName: String): PolicyActionResult
    fun isPackageSuspended(packageName: String): Boolean
    fun applyBrowserUrlBlocklist(domains: List<String>): PolicyActionResult
    fun clearBrowserUrlBlocklist(): PolicyActionResult
    fun setGrayscaleEnabled(enabled: Boolean): PolicyActionResult
    fun setInstallAppsDisallowed(disallowed: Boolean): PolicyActionResult =
        PolicyActionResult(false, false, "Device Owner required for OS-level install restriction.")
}

/**
 * Native Android DevicePolicyManager wrapper.
 *
 * Never reports success unless Android confirms the actual policy state
 * (e.g., via isUninstallBlocked / isPackageSuspended and empty failed-packages array).
 */
@Singleton
class DeviceOwnerController @Inject constructor(
    @ApplicationContext private val context: Context
) : PackagePolicyController {

    private val dpm: DevicePolicyManager
        get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private val admin
        get() = CommitmentDeviceAdminReceiver.componentName(context)

    override fun isDeviceOwner(): Boolean =
        try {
            dpm.isDeviceOwnerApp(context.packageName)
        } catch (_: Exception) {
            false
        }

    override fun setSelfUninstallBlocked(blocked: Boolean): PolicyActionResult =
        setPackageUninstallBlocked(context.packageName, blocked)

    override fun setPackageUninstallBlocked(packageName: String, blocked: Boolean): PolicyActionResult {
        if (!isDeviceOwner()) {
            return PolicyActionResult(
                succeeded = false,
                verifiedBySystem = false,
                message = "Device Owner privileges are not active."
            )
        }
        return try {
            dpm.setUninstallBlocked(admin, packageName, blocked)
            val confirmed = dpm.isUninstallBlocked(admin, packageName) == blocked
            PolicyActionResult(
                succeeded = confirmed,
                verifiedBySystem = confirmed,
                message = if (confirmed) {
                    "Uninstall block=$blocked confirmed for $packageName."
                } else {
                    "Android did not confirm uninstall block=$blocked for $packageName."
                }
            )
        } catch (e: SecurityException) {
            PolicyActionResult(false, false, "SecurityException setting uninstall block: ${e.message}")
        } catch (e: Exception) {
            PolicyActionResult(false, false, "Error setting uninstall block: ${e.message}")
        }
    }

    override fun suspendPackage(packageName: String): PolicyActionResult =
        setPackageSuspendedInternal(packageName, suspend = true)

    override fun unsuspendPackage(packageName: String): PolicyActionResult =
        setPackageSuspendedInternal(packageName, suspend = false)

    override fun isPackageSuspended(packageName: String): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.isPackageSuspended(admin, packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Pushes managed Chrome/Chromium URLBlocklist restrictions via DevicePolicyManager
     * so users cannot bypass suspended apps by opening their mobile web versions.
     */
    override fun applyBrowserUrlBlocklist(domains: List<String>): PolicyActionResult {
        if (!isDeviceOwner()) {
            return PolicyActionResult(false, false, "Device Owner required for managed browser URL blocking.")
        }
        val cleaned = domains.map {
            it.trim().lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .substringBefore("/")
        }
            .filter { it.isNotBlank() }
            .distinct()
        val jsonArray = JSONArray(cleaned).toString()
        val bundle = Bundle().apply {
            putString("URLBlocklist", jsonArray)
        }
        return try {
            var appliedCount = 0
            var verifiedCount = 0
            MANAGED_BROWSER_PACKAGES.forEach { browserPkg ->
                try {
                    context.packageManager.getApplicationInfo(browserPkg, 0)
                    dpm.setApplicationRestrictions(admin, browserPkg, bundle)
                    appliedCount++
                    val actual = dpm.getApplicationRestrictions(admin, browserPkg)?.getString("URLBlocklist")
                    if (actual == jsonArray) verifiedCount++
                } catch (_: PackageManager.NameNotFoundException) {
                    // Browser not installed on this device
                }
            }
            val verified = if (cleaned.isEmpty()) {
                verifiedCount == appliedCount
            } else {
                appliedCount > 0 && verifiedCount == appliedCount
            }
            PolicyActionResult(
                succeeded = appliedCount > 0 || cleaned.isEmpty(),
                verifiedBySystem = verified,
                message = "Applied URLBlocklist (${cleaned.size} domains) to $verifiedCount/$appliedCount browser(s)."
            )
        } catch (e: Exception) {
            PolicyActionResult(false, false, "Failed to apply browser URL blocklist: ${e.message}")
        }
    }

    override fun clearBrowserUrlBlocklist(): PolicyActionResult =
        applyBrowserUrlBlocklist(emptyList())

    /**
     * Toggles Android system grayscale (monochrome daltonizer) via Device Owner secure settings.
     */
    override fun setGrayscaleEnabled(enabled: Boolean): PolicyActionResult {
        if (!isDeviceOwner()) {
            return PolicyActionResult(false, false, "Device Owner required for system grayscale.")
        }
        return try {
            dpm.setSecureSetting(admin, "accessibility_display_daltonizer_enabled", if (enabled) "1" else "0")
            if (enabled) {
                dpm.setSecureSetting(admin, "accessibility_display_daltonizer", "0") // Monochrome
            }
            val readBack = try {
                android.provider.Settings.Secure.getInt(
                    context.contentResolver,
                    "accessibility_display_daltonizer_enabled",
                    0
                ) == (if (enabled) 1 else 0)
            } catch (_: Exception) {
                false
            }
            PolicyActionResult(readBack, readBack, "System grayscale=${enabled} (verified=$readBack).")
        } catch (e: Exception) {
            PolicyActionResult(false, false, "Failed to toggle grayscale: ${e.message}")
        }
    }

    /**
     * Toggles Android's OS-level `DISALLOW_INSTALL_APPS` user restriction in Device Owner mode.
     */
    override fun setInstallAppsDisallowed(disallowed: Boolean): PolicyActionResult {
        if (!isDeviceOwner()) {
            return PolicyActionResult(false, false, "Device Owner required for OS-level install lock.")
        }
        return try {
            if (disallowed) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS)
            } else {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS)
            }
            val confirmed = dpm.getUserRestrictions(admin).getBoolean(UserManager.DISALLOW_INSTALL_APPS, false) == disallowed
            PolicyActionResult(confirmed, confirmed, "DISALLOW_INSTALL_APPS=$disallowed (verified=$confirmed).")
        } catch (e: Exception) {
            PolicyActionResult(false, false, "Failed to update install restriction: ${e.message}")
        }
    }

    companion object {
        private val MANAGED_BROWSER_PACKAGES = listOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.brave.browser",
            "com.microsoft.emmx"
        )
    }

    private fun setPackageSuspendedInternal(
        packageName: String,
        suspend: Boolean
    ): PolicyActionResult {
        if (!isDeviceOwner()) {
            return PolicyActionResult(
                succeeded = false,
                verifiedBySystem = false,
                message = "Cannot change suspension for $packageName: Device Owner is not active."
            )
        }
        if (packageName == context.packageName) {
            return PolicyActionResult(
                succeeded = false,
                verifiedBySystem = false,
                message = "Refusing to suspend Commitment Blocker itself."
            )
        }
        return try {
            val failed = dpm.setPackagesSuspended(admin, arrayOf(packageName), suspend)
            val failedList = failed?.toList().orEmpty()
            val confirmed = failedList.isEmpty() && (dpm.isPackageSuspended(admin, packageName) == suspend)
            PolicyActionResult(
                succeeded = confirmed,
                verifiedBySystem = confirmed,
                message = if (confirmed) {
                    "Package $packageName suspended=$suspend verified by DevicePolicyManager."
                } else {
                    "DevicePolicyManager failed to set suspended=$suspend for $packageName (failed=$failedList)."
                }
            )
        } catch (e: PackageManager.NameNotFoundException) {
            PolicyActionResult(false, false, "Package $packageName is not installed.")
        } catch (e: SecurityException) {
            PolicyActionResult(false, false, "SecurityException suspending $packageName: ${e.message}")
        } catch (e: Exception) {
            PolicyActionResult(false, false, "Failed to set suspended=$suspend for $packageName: ${e.message}")
        }
    }
}
