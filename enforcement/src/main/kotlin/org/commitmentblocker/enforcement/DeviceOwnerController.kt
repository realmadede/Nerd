package org.commitmentblocker.enforcement

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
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
