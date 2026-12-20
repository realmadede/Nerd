# Device Owner Provisioning Guide (Optional Power-User Mode)

**Nerd works out of the box on standard Android phones without ADB** using **Usage Access + Accessibility Service**.

If you want **stronger OS-level protection** — hardware-enforced package suspension (`DevicePolicyManager.setPackagesSuspended()`), uninstall blocking during active commitments, and Chrome managed URL policies — you can optionally provision Nerd as **Device Owner** via ADB.

## Prerequisites

1. A physical Android device (Android 8.0 / API 26 or newer) or an Android emulator.
2. **USB Debugging** enabled in *Settings → Developer options*.
3. **No accounts or work profiles** currently registered on the device (Android enforces this requirement before allowing `dpm set-device-owner`). You can re-add your accounts immediately after provisioning completes.

## Step-by-Step Provisioning via ADB

1. **Install the APK**:
   ```bash
   adb install -r Nerd-latest.apk
   ```
2. **Temporarily remove all accounts and secondary users/work profiles** in *Settings → Passwords & accounts* (and *Settings → System → Multiple users* if applicable).
3. **Set Nerd as Device Owner**:
   ```bash
   adb shell dpm set-device-owner org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver
   ```
   Expected output:
   ```text
   Success: Device owner set to package ComponentInfo{org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver}
   Active admin set to component {org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver}
   ```
4. **Grant Usage Access**:
   - Open Nerd → *System* tab → tap **Usage** and enable it for **Nerd**, OR via ADB:
     ```bash
     adb shell appops set org.commitmentblocker GET_USAGE_STATS allow
     ```
5. **(Recommended) Enable Accessibility**:
   - Open *System* tab → tap **Accessibility** and enable **Nerd** for instant mid-session enforcement, browser website blocking, and the optional 10-second Mindful Pause.
6. **Re-add your Google/personal accounts** in Android Settings.
7. **Verify**:
   - Open the **Shield** tab after activating a commitment — the status banner will confirm **OS-level Shield active**.

## Removing Device Owner (Only When No Commitment Is Active)

When your commitment has expired and you wish to uninstall Nerd:
- Debug builds can be cleared via ADB:
  ```bash
  adb shell dpm remove-active-admin org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver
  ```
- Release builds without `android:testOnly="true"` require a factory reset to remove Device Owner (by design, Nerd never exposes a removal button during an active commitment).
