package org.commitmentblocker.enforcement

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log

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
        return "Disabling Commitment Blocker administrator is restricted during an active commitment."
    }

    companion object {
        private const val TAG = "CommitmentDeviceAdmin"

        fun componentName(context: Context): ComponentName =
            ComponentName(context, CommitmentDeviceAdminReceiver::class.java)
    }
}
