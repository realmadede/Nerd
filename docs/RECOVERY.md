# Device Recovery Procedure

**Nerd** enforces fail-closed behavior during an active commitment while preserving essential phone functions (calling, emergency dialing, home launcher, and Android Settings).

If you experience a **genuine technical failure** (for example, corrupted local storage triggering fail-closed mode, an OS upgrade breaking Accessibility/Usage Access, or an unrecoverable app crash):

## Level 1: Standard Install Recovery (No Device Owner)
1. Open the **System** tab in Nerd and check the **Permissions** card (`Usage Access`, `Do Not Disturb`, `Accessibility`).
2. Confirm *Usage Access* is granted in *Settings → Apps → Special app access → Usage access*, and *Accessibility* is enabled in *Settings → Accessibility → Installed apps → Nerd*.
3. Set *Settings → Apps → Nerd → Battery → Unrestricted* if your phone's battery manager is stopping background enforcement.
4. Reboot your phone normally; `BootAndTimeReceiver` and `ReconciliationWorker` automatically re-synchronize time anchors, daily resets, and active limits.

## Level 2: ADB Recovery (Developer / Debug Devices)
If USB Debugging is enabled and you need to inspect logs or clear a debug Device Owner installation:
```bash
# Inspect Nerd logs
adb logcat -s CommitmentDeviceAdmin AndroidRuntime

# On debug/testOnly builds, remove active Device Owner admin if necessary
adb shell dpm remove-active-admin org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver
```

## Level 3: Full Device Recovery (Production Device Owner Mode)
If you manually provisioned **Device Owner** via ADB on a production release build (which intentionally blocks ordinary uninstallation during an active commitment):
1. Back up your personal files (and export an encrypted `.nerdbackup` from Nerd's *System* tab if accessible).
2. Perform a standard **Factory Data Reset** from *Android Settings → System → Reset options* or via **Android Hardware Recovery Mode** (device-specific power + volume key combination at boot).
3. After factory reset, Device Owner privileges and all OS-level package suspensions are completely cleared by Android.
