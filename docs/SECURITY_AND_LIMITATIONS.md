# Security Model & Known Android Limitations

**Nerd** is designed to resist impulsive self-sabotage during an active commitment while being completely transparent about what Android can and cannot guarantee. **We never claim absolute tamper-proof protection.**

## Enforcement Invariants

1. **Engine-Enforced Immutability**: All 14 prohibited mutations (editing limits, adding/removing apps, pausing, cancelling, resetting usage, adding extra minutes, temporary unlocks, changing duration/expiration) are rejected at the domain engine (`CommitmentEngine`) and persistence layers, not merely hidden in the UI.
2. **Two Enforcement Tiers (Honest Separation)**:
   - **Standard No-ADB Mode (Default)**: Uses `UsageStatsManager` + `CommitmentAccessibilityService` ("Nerd Shield") + `ForegroundMonitorService` + Device Admin (`<force-lock />`) for live monotonic foreground tracking, instant `TYPE_ACCESSIBILITY_OVERLAY` blocking + `GLOBAL_ACTION_HOME` kick-out, Uninstall lock + Settings guard (blocking Force stop / Uninstall / Deactivate screens during active commitments), optional Bedtime Lock (`lockNow()`), optional `BlockedAppNotificationListenerService` notification & quick-reply suppression, Focus app-locking, lockdown windows, browser URL blocking (Chrome, Brave, Edge, Firefox, Samsung Internet, Opera), and the optional 10-second Mindful Pause.
   - **Device Owner Mode (Optional Power-User Upgrade)**: Adds OS-level `DevicePolicyManager.setPackagesSuspended()`, `setUninstallBlocked()`, and managed Chrome URL policies. `PolicyVerifier` never reports OS-level Device Owner protection unless Android confirms `isDeviceOwnerApp()`, `isAdminActive()`, and `isUninstallBlocked()`.
3. **Keystore HMAC Integrity & Fail-Closed Behavior**: Active commitment records are signed with an `HmacSHA256` key in `AndroidKeyStore`. If Room data is missing or fails HMAC verification while the secondary protection marker is active, `EnforcementCoordinator` fails closed by keeping tracked packages locked rather than silently unlocking them.
4. **Essential System Safety**: Android Settings, emergency calling, dialer/telecom, SystemUI, and the default home launcher are strictly excluded from blocking and suspension.
5. **Local-First & Zero Telemetry**: All data lives in local Room + DataStore with `android:allowBackup="false"`. The `INTERNET` permission is used exclusively to fetch public GitHub Releases (`realmadede/Nerd`) over HTTPS with mandatory SHA-256 digest verification; exported PDF statements are sealed offline with SHA-256 + Keystore HMAC, and backups use AES-256-GCM with PBKDF2-HMAC-SHA256 key derivation.

## Known Android Limitations & Honest Bypass Assessment

### 1. Standard Mode vs. Device Owner Mode
- In **Standard Mode** (without ADB Device Owner), Nerd requires an active Device Admin (Android greys out *Uninstall* until the commitment ends and releases admin automatically) and Accessibility ("Nerd Shield") to guard Nerd's App info, *Force stop*, and *Deactivate* screens. Because the Settings guard inspects on-screen text, OEM Settings builds and uncommon locales can differ.
- In **Device Owner Mode**, Android enforces OS-level package suspension and blocks ordinary uninstallation at the system policy layer without relying on UI text guards.

### 2. System Applications & Unsuspendable Packages
- Packages running under `SYSTEM_UID`, critical OS components, default dialer/emergency apps, and the active home launcher cannot and must not be suspended.

### 3. Usage Tracking & Enforcement Latency
- When `CommitmentAccessibilityService` is active, `UsageStatsTracker` measures foreground time directly via monotonic `SystemClock.elapsedRealtime()` ticks every 5 seconds, avoiding OEM `UsageStatsManager.queryEvents()` buffering delays and kicking out apps mid-session within ~1–5 seconds of hitting a limit.
- When Accessibility is disabled, `UsageStatsTracker` falls back to `UsageStatsManager.queryEvents()`, which can experience OEM batching latency and cannot close apps without Device Owner.

### 4. Battery Optimization, Force-Stop & Process Killing
- Swiping Nerd from Recents does not stop protection: `ForegroundMonitorService` (`START_STICKY`), `WorkManager`, `AlarmManager`, and `CommitmentAccessibilityService` recover automatically.
- On aggressive OEM skins (e.g., Samsung One UI, Xiaomi MIUI), setting **Settings → Apps → Nerd → Battery → Unrestricted** prevents the OS from sleeping background monitoring after reboot.
- Running *Force Stop* in Android Settings suppresses background receivers until Nerd is reopened; OS-level Device Owner suspensions persist even if force-stopped.

### 5. Clock & Timezone Manipulation Without External NTP
- Within a single boot session, `TimeIntegrityEngine` measures elapsed time strictly via monotonic `SystemClock.elapsedRealtime()` deltas, making in-session forward or backward clock jumps ineffective.
- Daily resets use the timezone persisted at activation, so changing the device timezone has no effect.
- **Offline Cross-Reboot Limitation**: Because Nerd works completely offline without an external trusted time server, `elapsedRealtime()` resets to `0` on reboot. While `TimeIntegrityEngine` rejects backward clock jumps and suspicious multi-day leaps (`> 7 days` in a single offline reboot), small repeated RTC clock nudges across many reboots cannot be 100% prevented offline.

### 6. Safe Mode, ADB, Custom Recovery, Root, and Factory Reset
- **Safe Mode**: Third-party Accessibility and foreground services do not run in Safe Mode, though Device Owner package suspensions enforced by the OS persist.
- **ADB / Root / Custom Recovery / Factory Reset**: Sufficiently privileged OS access or a hardware Factory Reset remains an OS-level escape hatch.
