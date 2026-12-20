# Security Model & Known Android Limitations

Personal Commitment Blocker is designed to resist impulsive self-sabotage during an active commitment while being completely transparent about what Android can and cannot guarantee. **We never claim absolute tamper-proof protection.**

## Enforcement Invariants

1. **Engine-Enforced Immutability**: All 14 prohibited mutations (editing limits, adding/removing apps, pausing, cancelling, resetting usage, adding extra minutes, temporary unlocks, changing duration/expiration) are rejected at the domain engine (`CommitmentEngine`) and persistence layers, not merely hidden in the UI.
2. **Verified Policy State**: `DeviceOwnerController` and `PolicyVerifier` query `DevicePolicyManager.isDeviceOwnerApp()`, `isAdminActive()`, `isUninstallBlocked()`, and `isPackageSuspended()` after every policy call and never report protection active unless Android confirms it.
3. **Keystore HMAC Integrity & Fail-Closed Behavior**: Active commitment records are signed with an `HmacSHA256` key in `AndroidKeyStore`. If Room data is missing or fails HMAC verification while the secondary protection marker is active, `EnforcementCoordinator` fails closed by keeping tracked packages suspended rather than silently unlocking them.
4. **Essential System Safety**: Android Settings, emergency calling, dialer/telecom, SystemUI, and the default home launcher are strictly excluded from suspension.
5. **Fully Offline**: The manifest declares no `INTERNET` permission and sets `android:allowBackup="false"` so cloud backup/restore cannot wipe commitment state.

## Known Android Limitations & Honest Bypass Assessment

### 1. System Applications & Unsuspendable Packages
- Packages running under `SYSTEM_UID`, critical OS components, default dialer/emergency apps, and the active home launcher cannot or must not be suspended.
- Some OEM-customized system apps may reject `setPackagesSuspended()` and appear in the failed-packages return array; the app verifies suspension eligibility before activation and refuses activation if any selected package is ineligible.

### 2. Usage Event Delivery & Enforcement Latency
- `UsageStatsManager.queryEvents()` delivers foreground transition events with slight OS batching latency, and `ForegroundMonitorService` reconciles every 5 seconds while the screen is interactive (supplemented by the optional `CommitmentAccessibilityService` and `WorkManager` every 15 minutes).
- **Practical impact**: An app may overshoot its daily limit by a few seconds (typically 1–5s) before `DevicePolicyManager.setPackagesSuspended()` executes.

### 3. Force-Stop & Process Killing
- Standard Android users can swipe the app from Recents; `ForegroundMonitorService` (`START_STICKY`), `WorkManager`, and `AlarmManager` recover monitoring automatically.
- If a user explicitly runs *Force Stop* in Android Settings (or via ADB), Android suppresses background receivers until the user or a system event restarts the app. Packages that are **already suspended** remain suspended at the OS level even if the app is force-stopped.

### 4. Clock & Timezone Manipulation Without External NTP
- Within a single boot session, `TimeIntegrityEngine` measures elapsed time strictly via monotonic `SystemClock.elapsedRealtime()` deltas, making in-session forward or backward clock jumps ineffective.
- Daily resets use the timezone persisted at activation, so changing the device timezone has no effect.
- **Offline Cross-Reboot Limitation**: Because the app is strictly offline (no external trusted NTP server or remote clock authority), `elapsedRealtime()` resets to `0` on reboot. While `TimeIntegrityEngine` rejects backward clock jumps and suspicious multi-day leaps (`> 7 days` in a single offline reboot), a determined user who repeatedly reboots and nudges the BIOS/RTC clock forward by small increments across many reboots cannot be 100% prevented without a trusted external time server or hardware-attested secure time.

### 5. Safe Mode, ADB, Custom Recovery, Root, and Factory Reset
- **Safe Mode**: Third-party foreground services do not run in Safe Mode, though Device Owner package suspensions enforced by the OS persist.
- **ADB / Root / Custom Recovery**: A user with USB debugging + `adb`, an unlocked bootloader, root access, or custom recovery can modify or wipe the device.
- **Factory Reset**: Performing a factory reset from Android Recovery (hardware button combo) will wipe the device and remove Device Owner. This is an intentional OS-level escape hatch and remains a known bypass.
