package org.commitmentblocker.enforcement

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import org.commitmentblocker.persistence.WidgetRefreshSignal

/**
 * DeviceAdminReceiver used for Device Owner provisioning.
 *
 * Provisioning command (requires no user accounts on device):
 * adb shell dpm set-device-owner org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver
 */
class CommitmentDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "Device admin enabled for Commitment Blocker.")
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        Log.i(TAG, "Device Owner provisioning complete.")
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Disabling Nerd's device admin removes uninstall protection and Bedtime screen lock for any active commitment."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.w(TAG, "Device admin disabled for Nerd.")
        WidgetRefreshSignal.send(context)
    }

    companion object {
        private const val TAG = "CommitmentDeviceAdmin"

        fun componentName(context: Context): ComponentName =
            ComponentName(context, CommitmentDeviceAdminReceiver::class.java)
    }
}
