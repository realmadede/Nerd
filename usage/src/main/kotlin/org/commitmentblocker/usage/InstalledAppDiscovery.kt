package org.commitmentblocker.usage

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import dagger.hilt.android.qualifiers.ApplicationContext
import org.commitmentblocker.security.PolicyVerifier
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledAppInfo(
    val packageName: String,
    val displayName: String,
    val icon: Drawable?,
    val isSystemApp: Boolean,
    val isEligible: Boolean,
    val ineligibilityReason: String?
)

/**
 * Dynamically discovers installed user-launchable applications via Android PackageManager.
 * No application names or package identifiers are ever hardcoded or pre-selected.
 */
@Singleton
class InstalledAppDiscovery @Inject constructor(
    @ApplicationContext private val context: Context,
    private val policyVerifier: PolicyVerifier
) {

    fun discoverApplications(includeIneligible: Boolean = false): List<InstalledAppInfo> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)

        val uniquePackages = resolved
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()

        return uniquePackages.mapNotNull { packageName ->
            try {
                val appInfo = pm.getApplicationInfo(packageName, 0)
                val label = pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                    ?: packageName
                val icon = try {
                    pm.getApplicationIcon(appInfo)
                } catch (_: Exception) {
                    null
                }
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val (eligible, reason) = policyVerifier.isPackageEligibleForSuspension(packageName)

                if (!includeIneligible && !eligible) {
                    null
                } else {
                    InstalledAppInfo(
                        packageName = packageName,
                        displayName = label,
                        icon = icon,
                        isSystemApp = isSystem,
                        isEligible = eligible,
                        ineligibilityReason = reason
                    )
                }
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }.sortedBy { it.displayName.lowercase() }
    }

    fun getAppLabel(packageName: String): String {
        val pm = context.packageManager
        return try {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() } ?: packageName
        } catch (_: Exception) {
            packageName
        }
    }

    fun getAppIcon(packageName: String): Drawable? {
        val pm = context.packageManager
        return try {
            pm.getApplicationIcon(packageName)
        } catch (_: Exception) {
            null
        }
    }
}
