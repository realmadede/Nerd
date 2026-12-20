# Device Owner Provisioning Guide

Personal Commitment Blocker requires Android **Device Owner** (`DevicePolicyManager`) privileges to suspend applications at the OS level and prevent ordinary uninstallation during an active commitment.

> **Important:** Activation is intentionally refused unless Device Owner mode is active and confirmed by Android.

## Prerequisites

1. A physical Android device (Android 8.0 / API 26 or newer) or an Android emulator.
2. **USB Debugging** enabled in *Settings -> Developer options*.
3. **No accounts or work profiles** currently registered on the device (Android enforces this requirement before allowing `dpm set-device-owner`). You can re-add your accounts immediately after provisioning completes.

## Step-by-Step Provisioning via ADB

1. **Install the APK**:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
2. **Temporarily remove all accounts and secondary users/work profiles** in *Settings -> Passwords & accounts* (and *Settings -> System -> Multiple users* if applicable).
3. **Set Commitment Blocker as Device Owner**:
   ```bash
   adb shell dpm set-device-owner org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver
   ```
   Expected output:
   ```text
   Success: Device owner set to package ComponentInfo{org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver}
   Active admin set to component {org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver}
   ```
4. **Grant Usage Access**:
   - Open Commitment Blocker -> *Protection* tab -> tap **Usage Access** and enable it for **Commitment Blocker**, OR via ADB:
     ```bash
     adb shell appops set org.commitmentblocker GET_USAGE_STATS allow
     ```
5. **(Optional) Enable Accessibility Detector**:
   - Open *Protection* tab -> tap **Accessibility** and enable *Commitment Blocker Usage Detector* for lower-latency foreground detection and suspended-launch attempt tracking.
6. **Re-add your Google/personal accounts** in Android Settings.
7. **Verify**:
   - Open the *Protection* tab and tap **Verify Now**. Confirm that *Device Owner active*, *DeviceAdminReceiver active*, and *Usage Access* all show green checkmarks.

## Removing Device Owner (Only When No Commitment Is Active)

When your commitment has expired and you wish to uninstall the app:
- Debug builds can be cleared via ADB:
  ```bash
  adb shell dpm remove-active-admin org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver
  ```
- Release builds without `android:testOnly="true"` require a factory reset to remove Device Owner if the app itself does not call `clearDeviceOwnerApp()` (by design, the app never exposes a removal button during an active commitment).
