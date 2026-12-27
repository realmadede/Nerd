<p align="center">
  <img src="docs/images/nerd-mark.svg" alt="Nerd" width="84" height="84" />
</p>

<h1 align="center">Nerd</h1>

<p align="center">
  <strong>Your personal commitment blocker, focus companion, and private money ledger for Android.</strong><br/>
  Immutable daily app limits, deep focus with habits &amp; school timetable, private expenses &amp; loans, real-data insights, and instant encrypted Drive backup — 100% local with zero accounts, zero ads, and zero telemetry.
</p>

<p align="center">
  <a href="https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk">
    <img src="https://img.shields.io/github/v/release/realmadede/Nerd?style=for-the-badge&logo=android&logoColor=white&label=DOWNLOAD%20APK&color=1D9BF0&labelColor=16181C" alt="Download APK" />
  </a>
  <a href="https://github.com/realmadede/Nerd/releases">
    <img src="https://img.shields.io/badge/RELEASES-GITHUB-00BA7C?style=for-the-badge&logo=github&logoColor=white&labelColor=16181C" alt="GitHub Releases" />
  </a>
  <a href="#documentation">
    <img src="https://img.shields.io/badge/DOCS-GUIDES-2F3336?style=for-the-badge&labelColor=16181C" alt="Docs" />
  </a>
</p>

<p align="center">
  <a href="https://github.com/realmadede/Nerd/actions/workflows/ci.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/realmadede/Nerd/ci.yml?branch=main&label=Nerd%20CI&logo=github" alt="Nerd CI" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%E2%80%9336)-1D9BF0?logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/built%20with-Kotlin%20%C2%B7%20Compose%20%C2%B7%20Liquid%20Glass-7F52FF" alt="Built with Kotlin, Compose, and Liquid Glass" />
  <img src="https://img.shields.io/badge/size-~2.3%20MB%20R8-00BA7C" alt="APK size" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/license-PolyForm%20NC%201.0.0-536471" alt="PolyForm Noncommercial 1.0.0" />
  </a>
  <a href="https://github.com/realmadede/Nerd/stargazers">
    <img src="https://img.shields.io/github/stars/realmadede/Nerd?color=1D9BF0" alt="GitHub Stars" />
  </a>
</p>

<p align="center">
  <a href="#install">Install</a> ·
  <a href="#why-nerd">Features</a> ·
  <a href="#compatibility--requirements">Compatibility</a> ·
  <a href="#standard-mode-vs-optional-device-owner">Enforcement</a> ·
  <a href="#for-developers--architecture">Architecture</a> ·
  <a href="#documentation">Docs</a> ·
  <a href="https://github.com/realmadede/Nerd/releases">Releases</a>
</p>

<p align="center">
  <img src="docs/images/nerd-banner.svg" alt="Nerd — Shield, Focus, Habits, Timetable, Expenses, Insights" width="100%" />
</p>

---

## Why Nerd

> **Core Product Principle**  
> Once a commitment is activated, you cannot change, weaken, pause, override, or cancel its restrictions until the commitment reaches its persisted expiration timestamp.

<p align="center">
  <strong>100% local · Zero telemetry · No ADB required · ~2.3 MB R8-optimized APK</strong>
</p>

<table>
  <tr>
    <td width="33%" valign="top">
      <strong>Immutable Shield</strong><br/>
      Lock independent daily limits (30–120 min) for any installed app for 14+ days. Automatically blocks Lite/clone siblings (like Instagram Lite or TikTok Lite), companion web domains across browsers, daily lockdown windows, Bedtime Lock, and optional Install Lock.
    </td>
    <td width="33%" valign="top">
      <strong>Focus, Habits &amp; Timetable</strong><br/>
      Timer, Pomodoro cycles, and Stopwatch with Breath Arrival, OLED Zen Mode, Hold-to-End 3s, singing-bowl bell, and automatic Do Not Disturb. Includes Check/Count/Timed habit streaks and a weekly school timetable with 1-hour &amp; 30-minute alerts.
    </td>
    <td width="33%" valign="top">
      <strong>Expenses, Bills &amp; Loans</strong><br/>
      Multi-currency local ledger (<code>TZS</code>, <code>USD</code>, <code>EUR</code>, <code>GBP</code>, <code>KES</code>, <code>UGX</code>) across clean <strong>Spending · Bills · Loans</strong> views, inline calendar, subscription renewal reminders, friend-loan tracking, PIN/Biometric lock, and cryptographically sealed PDF statements.
    </td>
  </tr>
  <tr>
    <td width="33%" valign="top">
      <strong>Real-Data Insights</strong><br/>
      Live 0–100 Discipline Score ring, OLS burn-rate trajectory with volatility bands, 8-week (56-day) consistency heatmap, 7-day Focus &amp; screen-time charts, interactive 24-hour circadian rhythm, and post-Day-14 Adaptive Analysis.
    </td>
    <td width="33%" valign="top">
      <strong>Instant Drive Auto-Backup</strong><br/>
      AES-256-GCM passphrase-encrypted <code>.nerdbackup</code> archives with automatic change-driven sync to Google Drive, OneDrive, Nextcloud, Proton Drive, or Samsung Drive via Android's Storage Access Framework — zero servers, zero accounts.
    </td>
    <td width="33%" valign="top">
      <strong>Responsive Home Widget</strong><br/>
      One OLED glass widget adapting across 4 sizes (<code>Compact</code>, <code>4×2</code>, <code>4×3</code>, <code>4×4</code>) with live countdown, Discipline Score ring, 7-day trend, Pause/Resume &amp; mode switching, one-tap Quick Expense, and Quick Settings Tile.
    </td>
  </tr>
</table>

---

## Compatibility & Requirements

| Dimension | Supported |
|---|---|
| **Android Versions** | Android 8.0 – 16 (`API 26–36`, `targetSdk 36`) |
| **Enforcement Mode** | Standard No-ADB mode out of the box · Optional Device Owner mode |
| **Required Permissions** | Usage Access, Accessibility, Device Admin (uninstall lock), Do Not Disturb, Notifications |
| **Storage & Privacy** | 100% local Room + DataStore · Zero accounts, zero ads, zero telemetry |
| **Package Size** | ~2.3 MB R8-minified & resource-shrunk APK |

---

## Standard Mode vs. Optional Device Owner

Everything works on any stock Android phone with **zero ADB**. Optional Device Owner adds OS-level enforcement for power users:

| Capability | Standard Mode (No ADB) | Device Owner Mode (Optional) | Controlled In |
|---|---|---|---|
| Daily app limits, Lite/sibling blocking &amp; lockdown windows | Yes (Accessibility overlay) | Yes (OS `setPackagesSuspended`) | **Shield** |
| Companion website blocking across Chrome, Brave, Edge, Firefox, Samsung Internet, Opera | Yes (URL bar detection) | Yes + Chrome `URLBlocklist` policy | **Shield** |
| Uninstall &amp; Force-Stop protection during active commitment | Yes (Device Admin + Settings guard) | Yes (OS `setUninstallBlocked`) | **Shield setup** |
| Bedtime Lock (screen force-lock during nightly window) | Yes (Device Admin `force-lock`) | Yes | **Shield setup** |
| Block new app installs during commitment | Yes (Play Store &amp; installer guard) | Yes (`DISALLOW_INSTALL_APPS`) | **Shield setup** |
| Focus Mode, DND, Habits, Timetable, Expenses, PDF, Drive Backup &amp; Widget | Yes | Yes + automatic OS grayscale | **Focus / Expenses / System** |

---

## Install

### 1. Direct APK Download (Recommended)

Download the latest signed release directly from GitHub:

- **Direct APK:** [Download Nerd-latest.apk](https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk)
- **All Releases &amp; SHA-256 Checksums:** [GitHub Releases](https://github.com/realmadede/Nerd/releases)

Optional SHA-256 verification on desktop or Termux:

```bash
curl -sLO "https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk"
curl -sLO "https://github.com/realmadede/Nerd/releases/latest/download/SHA256SUMS.txt"
sha256sum -c SHA256SUMS.txt --ignore-missing
```

### 2. Install via ADB (Optional — Bypasses Browser Sideload Prompts)

```bash
adb install Nerd-latest.apk
```

> [!TIP]
> Once installed, Nerd checks for new signed releases anonymously against GitHub Releases and verifies every update's **SHA-256** digest before opening the Android installer.

<details>
<summary><strong>Google Play Protect — "App blocked to protect your device" (Step-by-Step Fix)</strong></summary>

<br/>

When sideloading `Nerd-latest.apk` outside Google Play for the first time, Google Play Protect's **Enhanced Fraud Protection** may show a hard block because Nerd declares `BIND_ACCESSIBILITY_SERVICE` and `BIND_DEVICE_ADMIN` (required for app blocking and uninstall protection). This happens automatically for non-Play-Store app blockers and does not indicate malware.

1. Open the **Google Play Store** app.
2. Tap your **Profile icon** (top-right) → **Play Protect** → **Settings** (gear icon).
3. Temporarily toggle **OFF** **Scan apps with Play Protect**.
4. Open your Downloads folder and install **`Nerd-latest.apk`**.
5. Return to **Play Protect → Settings** and toggle **Scan apps with Play Protect** back **ON**.
6. *(Android 13+)* If Accessibility shows *"Restricted setting"*, open **Settings → Apps → Nerd → ⋮ (top-right) → Allow restricted settings**, then enable Nerd in Accessibility.

</details>

---

## How It Works

<details>
<summary><strong>Shield &amp; Anti-Bypass Engine</strong> · Shared family quotas, split-screen detection, and tamper-resistant clocks</summary>

- **App Family Quotas (`AppFamilyPolicy`):** Installing a Lite or modded variant (e.g., Instagram Lite, Instander, TikTok Lite, ReVanced) automatically inherits the parent app's daily quota and locks simultaneously when exhausted.
- **Multi-Window &amp; PiP Guard:** Scans all visible interactive windows so split-screen or Picture-in-Picture cannot bypass a locked app.
- **Tamper-Resistant Timekeeping (`TimeIntegrityEngine`):** Tracks monotonic `SystemClock.elapsedRealtime()` deltas against persisted anchors so changing the system clock or timezone cannot grant early unlocks or double resets.
- **Stricter-Only Mid-Commitment Changes:** Existing limits, apps, and durations are immutable until expiration; you may only add new apps or blocked domains.

</details>

<details>
<summary><strong>Focus Mode, Habits &amp; Weekly Timetable</strong> · Doze-immune alarms, Zen Mode, and gentle acoustics</summary>

- **Hardened Focus Service:** Persists live Timer, Pomodoro, and Stopwatch state across process kills, uses exact `AlarmManager` wakeups for Doze-immune completions, restores your previous Do Not Disturb mode cleanly, and plays a procedural singing-bowl chime.
- **Mindful Controls:** Optional 10-second Breath Arrival (`Inhale 4s · Exhale 6s`), full-screen OLED Zen Mode (keeps screen awake), and a 3-second Hold-to-End pill to stop impulsive quits.
- **Repetitive Growth Habits:** Check, Count, and Timed habits with custom weekly schedules (rest days never break streaks), 30-day consistency %, full historical best streaks, and "Never Miss Twice" cues.
- **School &amp; Personal Timetable:** Weekly schedule with 1-hour and 30-minute pre-class notifications, batched simultaneous alarms, and midnight-crossing support.

</details>

<details>
<summary><strong>Encrypted Backup &amp; Sealed PDF Statements</strong> · Zero-knowledge cloud sync and offline verification</summary>

- **AES-256-GCM Encrypted Backups:** Passphrase-derived (`PBKDF2WithHmacSHA256`) `.nerdbackup` archives with atomic Room restore transactions and Keystore-protected auto-backup credentials.
- **Instant Change-Driven Drive Sync:** Watches backed-up Room tables with an 8-second debounce, SHA-256 deduplication, and offline-to-online WorkManager retry across Google Drive, OneDrive, Nextcloud, Proton Drive, Dropbox, and Samsung Drive.
- **Tamper-Evident PDF Statements:** Generates offline A4 monthly financial statements sealed with SHA-256 + Android Keystore HMAC-SHA256, verifiable anytime in **Expenses → PDF Statement → Verify**.

</details>

<details>
<summary><strong>Permissions Explained</strong> · Why all 5 pre-activation checks are required</summary>

- **Usage Access:** Measures exact daily app minutes and catches gaps across background kills.
- **Accessibility:** Enforces app, Lite/sibling, website, and Force-Stop / Settings guards in real time.
- **Device Admin:** Locks uninstall while a commitment is active (and powers optional Bedtime Lock); releases automatically on expiration.
- **Do Not Disturb:** Automatically silences distractions during Focus sessions and restores your prior state afterward.
- **Notifications:** Keeps background monitoring, Focus countdowns, subscription reminders, and timetable alerts reliable.

</details>

---

## For Developers & Architecture

```mermaid
flowchart LR
    app[":app<br/>Compose Liquid Glass UI · Focus · Expenses · Widget"] --> commit[":commitment<br/>Engine · TimeIntegrity · AppFamilyPolicy"]
    app --> enforce[":enforcement<br/>DeviceOwner · Coordinator · BedtimeLock"]
    app --> usage[":usage<br/>Accessibility · UsageStats · ForegroundMonitor"]
    app --> sched[":scheduler<br/>ReconciliationWorker · Boot &amp; Midnight"]
    app --> persist[":persistence<br/>Room v7 DB · DataStore · ChangeTracker"]
    app --> analytics[":analytics<br/>DisciplineScore · TrendMath · Adaptive"]
    app --> sec[":security<br/>Keystore HMAC · PolicyVerifier · PassphraseVault"]
```

| Module | Responsibility |
|---|---|
| `:app` | Jetpack Compose Liquid Glass UI, Hilt DI, Focus/Timetable/Habits engines, Quantitative Expense Charts, Sealed PDF Exporter/Verifier, Encrypted Backup &amp; Instant Drive Sync, Auto-Updater, Responsive Widget |
| `:commitment` | Pure Kotlin JVM domain engine: `CommitmentEngine`, immutability invariants, `TimeIntegrityEngine`, `DailyResetEvaluator`, `ScheduleEvaluator`, `AppFamilyPolicy`, `BedtimeLock` |
| `:enforcement` | `CommitmentDeviceAdminReceiver`, `DeviceOwnerController`, `EnforcementCoordinator`, `BedtimeLockController` |
| `:usage` | `InstalledAppDiscovery`, `UsageStatsTracker`, `ForegroundMonitorService`, `CommitmentAccessibilityService`, `BlockedAppNotificationListenerService` |
| `:scheduler` | `ReconciliationWorker`, `CommitmentScheduler`, `BootAndTimeReceiver`, `MidnightResetReceiver` |
| `:persistence` | Room `CommitmentDatabase` (v7 with migrations `1→7`), DAOs, `CommitmentRepository`, `AppPreferencesDataStore`, `BackupDataChangeTracker` |
| `:analytics` | Pure Kotlin JVM `DisciplineScoreCalculator`, `AdaptiveAnalysisEngine`, `TrendMath` |
| `:security` | `KeystoreIntegrityManager` (Android Keystore HMAC-SHA256), `PolicyVerifier`, `BackupPassphraseVault` |

### Build & Run Tests

Requires **JDK 17+** and **Android SDK Platform 36** (`compileSdk = 36`, `minSdk = 26`):

```bash
# Run full JVM & Android unit test suite
./gradlew :commitment:test :analytics:test :persistence:testDebugUnitTest :app:testDebugUnitTest

# Build side-by-side Debug APK (org.commitmentblocker.debug)
./gradlew :app:assembleDebug

# Build R8-minified Release APK (~2.3 MB)
./gradlew :app:assembleRelease
```

---

## Documentation

- [Device Owner Provisioning Guide](docs/PROVISIONING.md) — Optional power-user OS-level enforcement setup
- [Security Model &amp; Known Limitations](docs/SECURITY_AND_LIMITATIONS.md) — Threat model, immutability invariants, and Android OEM caveats
- [Permissions &amp; Capabilities](docs/PERMISSIONS.md) — Full breakdown of every permission Nerd requests
- [Device Recovery Procedure](docs/RECOVERY.md) — Safe recovery steps for Device Owner setups
- [Privacy Policy](docs/PRIVACY_POLICY.md) — 100% local data policy with zero telemetry
- [Terms of Service](docs/TERMS_OF_SERVICE.md) — Usage terms
- [Licensing &amp; Dependency Audit](docs/LICENSES.md) — Third-party library licenses and attribution

---

## Privacy & Safety Guarantees

- **100% Local &amp; Offline:** Every expense, loan, habit, timetable slot, focus session, and commitment stays on your device in Room + DataStore. Zero analytics SDKs, zero ads, and zero cloud accounts.
- **Fail-Closed Integrity:** Active commitments are HMAC-signed with Android Keystore and are never overwritten or weakened by backup restores, clock changes, or reboots.
- **Safe System Exclusions:** Essential system apps (Settings, Phone/Dialer, Emergency, Launcher, Package Installer) can never be suspended or locked out.

---

## Contributing & Changelog

Bug reports, OEM compatibility notes, and noncommercial pull requests are welcome. Before opening a PR, verify the test suite and builds pass locally:

```bash
./gradlew :commitment:test :analytics:test :persistence:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
```

See [CHANGELOG.md](CHANGELOG.md) for release highlights or open a report on [GitHub Issues](https://github.com/realmadede/Nerd/issues).

---

## Star History

<a href="https://www.star-history.com/#realmadede/Nerd&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=realmadede/Nerd&type=Date&theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=realmadede/Nerd&type=Date" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=realmadede/Nerd&type=Date&theme=dark" />
  </picture>
</a>

---

## Attribution & License

- **Design &amp; UI Libraries:** Built with Jetpack Compose, optical Liquid Glass (`io.github.kyant0:backdrop`), **Plus Jakarta Sans**, and **Barlow Condensed**.
- **License:** Source code is available under the [PolyForm Noncommercial License 1.0.0](LICENSE) (source-available for noncommercial use; see [docs/LICENSES.md](docs/LICENSES.md)).

---

<p align="center">
  <img src="docs/images/nerd-mark.svg" alt="Nerd" width="32" height="32" /><br/>
  Built for Android by <strong>Bagomwa Raphael</strong> ·
  <a href="https://github.com/realmadede/Nerd/releases">Releases</a> ·
  <a href="https://github.com/realmadede/Nerd/issues">Report a bug</a> ·
  <a href="mailto:bagomwaraphael@gmail.com">Email</a> ·
  Star <a href="https://github.com/realmadede/Nerd">Nerd on GitHub</a> if it helps you stay focused
</p>
