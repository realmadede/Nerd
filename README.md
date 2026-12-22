# Nerd — Personal Commitment Blocker

[![CI](https://github.com/realmadede/Nerd/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/realmadede/Nerd/actions/workflows/ci.yml)
[![Download APK](https://img.shields.io/github/v/release/realmadede/Nerd?label=Download%20APK&color=2D6A3E)](https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk)
[![License: PolyForm Noncommercial 1.0.0](https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com)

### Official Preview — Meet Nerd

https://github.com/user-attachments/assets/84764634-1094-4fbb-b458-187743726802

## About This Repository

**Nerd** is a source-available, local-first, native Android discipline app built in Kotlin, Jetpack Compose, and optical Liquid Glass (`io.github.kyant0:backdrop`). Its source is licensed under the **PolyForm Noncommercial License 1.0.0**, which permits noncommercial use. Nerd keeps your data strictly on your phone—with **zero accounts, zero ads, and zero telemetry**, packaged into a **~2.3 MB** R8-optimized APK.

Inside one cohesive native app, **Nerd** combines:
- **Immutable Shield (App, Website, Notification & Schedule Blocking)**: Lock independent daily usage limits (30–120 min) for any installed apps for at least 14 consecutive days, add blocked websites across major browsers, and configure daily lockdown windows. Works on standard phones with **no ADB required** via Usage Access + Accessibility (with instant `TYPE_ACCESSIBILITY_OVERLAY` blocking, optional locked-app notification & quick-reply suppression, and monotonic foreground ticking), and upgrades to OS-level suspension & uninstall lock if optional **Device Owner** is provisioned.
- **Focus Mode, Automatic Pomodoro & Habits**: Bold **Barlow Condensed** **Timer**, **Stopwatch**, and automatic **Pomodoro cycles** (`5/15m`, `5/10m`, `10/20m` short/long breaks with completion chime + vibration), mode-aware controls, automatic Do Not Disturb (DND), optional 10-second Mindful Pause, linked To-Do tasks, Daily Habits, Quick Settings Tile, and a flagship **4×2 X Lights-Out Home Screen Widget** with live ticking countdown, circular Discipline Score ring, ticked commitment progress meter, and 1-tap Focus toggle.
- **Private Expenses, Subscriptions & Quantitative Charts**: Multi-currency local ledger (`TZS` default, `USD`, `EUR`, `GBP`, `KES`, `UGX`) with a compact Calendar Period selector (*This Week*, *Last Week*, *This Month*, *Last Month*, *Last 90 Days*), inline Liquid Glass Calendar for logging/editing past dates, searchable date-grouped *All Entries* modal built for 500+ records, editable/deletable monthly budgets across all 6 currencies, **Subscriptions tracker** with offline **7-day & 3-day renewal notifications**, income ledger, instant PIN/Biometric re-lock, quantitative charts (**Catmull-Rom cubic spline + OLS burn-rate projection + ±1σ volatility band**, dual-series Income vs. Spend bars, Shannon entropy category concentration), and **official Nerd-branded PDF statements** sealed with offline SHA-256 + Android Keystore HMAC verification (**Verify PDF**).
- **Rich Real-Data Insights**: Unified 0–100 Daily Discipline Score, 7-day Focus chart, Tracked App Usage & Opens + 7-day screen-time trend, **8-week (56-day) consistency heatmap**, interactive **24-hour circadian rhythm** (last 7 days' average Focus vs. tracked app minutes by hour), Habit streaks, Financial Pulse snapshot, and post-Day-14 **Adaptive Analysis**.
- **Encrypted Backup, Scheduled Drive Auto-Sync & Auto-Updater**: AES-256-GCM passphrase-encrypted `.nerdbackup` export/restore (with show/hide eye toggle, passphrase verification, and shake + haptic feedback), automatic provider detection (**Google Drive, OneDrive, Samsung, Nextcloud, Proton Drive, Dropbox**) with scheduled **24h / 7d / 30d Auto-Sync** & brief local sync notifications via Android's native Storage Access Framework, and automatic background GitHub Releases update prefetch with SHA-256 digest verification and one-tap in-app install.

> **Core Product Principle**
> Once a commitment is activated, you cannot change, weaken, pause, override, or cancel its restrictions until the commitment reaches its persisted expiration timestamp.

## Download
- **Direct APK Download**: [Download Nerd-latest.apk](https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk) *(starts downloading immediately on phone or desktop)*
- **All Releases & SHA-256 Checksums**: [GitHub Releases](https://github.com/realmadede/Nerd/releases)
- Every tagged release (`v*`) runs automated unit tests, builds an R8-shrunken signed release APK, and publishes `Nerd-latest.apk` and `SHA256SUMS.txt` via [.github/workflows/release.yml](.github/workflows/release.yml).

### Google Play Protect — "App blocked to protect your device" (Normal for Sideloading)

<p align="center">
  <img src="docs/images/play-protect-block.png" alt="Google Play Protect blocking sideloaded Nerd APK" width="280" />
</p>

When installing `Nerd-latest.apk` for the first time from GitHub, you may see a strict **Google Play Protect** block with only an **OK** button (no *"Install anyway"* option). **This can happen when sideloading an app blocker outside the Google Play Store.**

#### Why is it strictly blocked instead of a normal warning?
Google Play Protect's **Enhanced Fraud Protection** automatically hard-blocks *any* sideloaded APK (downloaded from a browser or file manager) that declares sensitive system permissions—specifically **`BIND_ACCESSIBILITY_SERVICE`** (`AccessibilityService`) or **`BIND_DEVICE_ADMIN`**.
- **Nerd requires Accessibility** so it can detect when a locked app hits its daily limit (or enters a Focus/Lockdown window) and automatically close it.
- Play Protect does **not** mean Nerd contains malware—it triggers automatically on every non-Play-Store app with those permissions.
- **100% verifiable:** Nerd's source code is public in this repository under the **PolyForm Noncommercial License 1.0.0**. The APK is built transparently by GitHub Actions (or you can build it yourself for a permitted noncommercial purpose).

#### How to Install Safely (Step-by-Step)
1. Open the **Google Play Store** app on your phone.
2. Tap your **Profile icon** (top-right) → **Play Protect** → **Settings** (gear icon, top-right).
3. Temporarily toggle **OFF** **"Scan apps with Play Protect"**.
4. Open your Downloads folder and tap **`Nerd-latest.apk`** to install it.
5. Once Nerd is installed, go back to **Play Protect → Settings** and toggle **"Scan apps with Play Protect"** back **ON**.
6. *(Android 13+ only)* When enabling **Settings → Accessibility → Installed apps → Nerd**, if Android says *"Restricted setting"*, open **Settings → Apps → Nerd → ⋮ (top-right) → Allow restricted settings**, then return to Accessibility and turn Nerd on.

*(Alternative for developers: installing via `adb install Nerd-latest.apk` from a computer bypasses the browser sideload block without changing Play Protect settings.)*

## Design & Attribution
- Visual direction combines **X Lights-Out OLED Black (`#000000` / `#16181C` / `#2F3336`)**, **High-Contrast White CTAs (`#EFF3F4`)**, and **X Electric Blue (`#1D9BF0`)** precision accents with **Plus Jakarta Sans** UI typography, bold **Barlow Condensed** tabular watch/countdown numerals, monochrome double-struck **`ℕ`** app icon, dynamic stretching Liquid Glass surfaces (`io.github.kyant0:backdrop`), Glisse-inspired modals/dialogs/inputs, and an elastic bottom dock.
- 100% local Room + DataStore storage with zero accounts and zero telemetry. Onboarding collects only your local display name (editable anytime from the top-right profile pill on the **System** tab).

## Key Features

- **Dynamic Application Selection**: Discovers eligible launcher apps via Android `PackageManager` (`<queries>`). No apps are hardcoded; Settings, dialer, emergency, and launcher apps are always excluded.
- **Independent Daily Limits (30–120 min)**: Per-app 1-minute precision limits that reset at midnight in your frozen activation timezone; unused minutes never roll over.
- **Immutable Commitment Lifecycle**: `DRAFT → VALIDATION → ACTIVE → EXPIRED`. Minimum 14 consecutive days (30 days default, custom durations supported). All 14 prohibited mutations are rejected in `CommitmentEngine`.
- **No-ADB Live Accessibility Enforcement + Optional Device Owner**: Standard installs enforce daily limits mid-session, lockdown windows, Focus app-locking, blocked websites (Chrome, Brave, Edge, Firefox, Samsung Internet, Opera), and the 10-second Mindful Pause. Optional Device Owner adds OS-level `setPackagesSuspended()` and `setUninstallBlocked()`.
- **Tamper-Resistant Timekeeping**: Uses `SystemClock.elapsedRealtime()` deltas and persisted time anchors (`TimeIntegrityEngine`) so changing the phone clock or timezone cannot grant early unlocks or double resets.
- **Quantitative Expenses & Subscriptions**: Inline Liquid Glass calendar for past-date entries, OLS linear regression burn-rate forecast with `±1σ√Δt` confidence band and $R^2$, Shannon concentration index, and automatic offline 7-day / 3-day subscription renewal alerts.
- **Insights & Post-Day-14 Adaptive Analysis**: Real-data 0–100 Daily Discipline Score, 8-week (56-day) consistency heatmap, 24-hour Focus vs. tracked-app rhythm averaged over the last 7 days, Habit streaks, Financial Pulse, and observational post-Day-14 recommendations.
- **Official Cryptographically Sealed PDF Statements**: Exports Nerd-branded A4 financial statements with embedded SHA-256 + Android Keystore HMAC seals verifiable offline in **Expenses → Verify PDF**.

## Module Architecture

| Module | Type | Responsibility |
|---|---|---|
| `:app` | Android App | Jetpack Compose Liquid Glass UI, Hilt DI, Focus Service, Quantitative Charts, Subscriptions & Reminders, PDF Exporter/Verifier, Encrypted Backup & Drive Sync, Auto-Updater, Home Screen Widget |
| `:commitment` | Kotlin JVM | `CommitmentEngine`, immutability rules, `TimeIntegrityEngine`, `DailyResetEvaluator`, `ScheduleEvaluator` |
| `:enforcement` | Android Lib | `CommitmentDeviceAdminReceiver`, `DeviceOwnerController`, `EnforcementCoordinator` |
| `:usage` | Android Lib | `InstalledAppDiscovery`, `UsageSessionAccumulator`, `UsageStatsTracker`, `ForegroundMonitorService`, `CommitmentAccessibilityService` |
| `:scheduler` | Android Lib | `ReconciliationWorker`, `CommitmentScheduler`, `BootAndTimeReceiver`, `MidnightResetReceiver` |
| `:persistence` | Android Lib | Room `CommitmentDatabase` (v4 with migrations `1→2→3→4`), DAOs, `CommitmentRepository`, `AppPreferencesDataStore` |
| `:analytics` | Kotlin JVM | `AdaptiveAnalysisEngine`, `DisciplineScoreCalculator` |
| `:security` | Android Lib | `KeystoreIntegrityManager` (Android Keystore HMAC-SHA256), `PolicyVerifier` |

## Build & Installation

### Prerequisites
- JDK 17+ (tested on Gradle 9.8.1)
- Android SDK Platform 36 (`compileSdk = 36`, `minSdk = 26`)

### Build & Run Tests
```bash
# Run all JVM & Android unit tests
./gradlew :commitment:test :analytics:test :persistence:testDebugUnitTest :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Build R8-minified release APK (~2.3 MB)
./gradlew :app:assembleRelease
```

## Documentation
- [Device Owner Provisioning Guide (Optional Power-User Mode)](docs/PROVISIONING.md)
- [Security Model & Known Android Limitations](docs/SECURITY_AND_LIMITATIONS.md)
- [Device Recovery Procedure](docs/RECOVERY.md)
- [Permissions & Privileged Capabilities](docs/PERMISSIONS.md)
- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Terms of Service](docs/TERMS_OF_SERVICE.md)
- [Licensing & Dependency Audit](docs/LICENSES.md)

## License
Nerd's source code is available under the **PolyForm Noncommercial License 1.0.0**. It is source-available, not an OSI-approved open-source license; use is permitted only for noncommercial purposes under the license terms. See [LICENSE](LICENSE) and [docs/LICENSES.md](docs/LICENSES.md).

---

### Support Nerd
If you find **Nerd** useful for protecting your focus, time, and habits, please consider giving the repository a **Star on GitHub**:

[![Star on GitHub](https://img.shields.io/github/stars/realmadede/Nerd?style=social)](https://github.com/realmadede/Nerd)

Built by **Bagomwa Raphael** · [bagomwaraphael@gmail.com](mailto:bagomwaraphael@gmail.com)
