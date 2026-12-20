# Device Recovery Procedure

Personal Commitment Blocker enforces fail-closed behavior during an active commitment, while preserving essential phone functions (calling, emergency dialing, home launcher, and Android Settings).

If you experience a **genuine technical failure** (for example, corrupted local storage triggering fail-closed mode, an OS upgrade breaking `UsageStatsManager`, or an unrecoverable app crash):

## Level 1: Non-Destructive Diagnostics
1. Open the **Protection** tab inside Commitment Blocker and tap **Verify Now** to inspect the live `DevicePolicyManager` status and the **Enforcement Audit Log**.
2. Confirm *Usage Access* is still granted in *Android Settings -> Apps -> Special app access -> Usage access*.
3. Reboot the device normally; `BootAndTimeReceiver` and `ReconciliationWorker` automatically re-synchronize time anchors, daily resets, and package suspension states.

## Level 2: ADB Recovery (Debug / Developer-Enabled Devices)
If USB Debugging is enabled and you need to inspect logs or recover a broken debug installation:
```bash
# Inspect Commitment Blocker logs
adb logcat -s CommitmentDeviceAdmin AndroidRuntime

# On debug/testOnly builds, remove active Device Owner admin if necessary
adb shell dpm remove-active-admin org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver
```

## Level 3: Full Device Recovery (Factory Reset)
Because production Device Owner mode intentionally prevents ordinary uninstallation during an active commitment:
1. Back up any personal media or files from your device via USB or standard user storage.
2. Perform a standard **Factory Data Reset** from *Android Settings -> System -> Reset options* or via **Android Hardware Recovery Mode** (device-specific power + volume key combination at boot).
3. After factory reset, Device Owner privileges and all package suspensions are completely cleared by Android.
