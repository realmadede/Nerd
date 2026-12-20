# Nerd — Personal Commitment Blocker

[![CI](https://github.com/realmadede/Nerd/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/realmadede/Nerd/actions/workflows/ci.yml)
[![Download APK](https://img.shields.io/github/v/release/realmadede/Nerd?label=Download%20APK&color=2D6A3E)](https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3--or--later-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com)

## About This Repository

**Nerd** is a fully open-source (`GPL-3.0-or-later`), local-first, native Android discipline instrument built in Kotlin and Jetpack Compose. It is designed to help you make deliberate decisions about your digital habits when thinking clearly and prevent you from impulsively reversing them later—with zero accounts, zero cloud sync, and zero telemetry.

Inside one cohesive local app, **Nerd** combines:
- **Immutable App Commitments (Device Owner)**: Lock independent daily usage allowances (30–120 min) for any installed apps for at least 14 consecutive days via `DevicePolicyManager`.
- **Focus Mode + To-Do with Automatic DND**: Link tasks to a dot-matrix focus timer that automatically enables Android Do Not Disturb and restores your prior notification policy when finished.
- **Private Expenses Tracker**: Local-only expense logging across 6 currencies (`USD`, `EUR`, `GBP`, `KES`, `UGX`, and `TZS` as default).
- **Opt-in GitHub Releases Updater**: Manual, user-triggered version checks against GitHub Releases.

> **Core Product Principle**
> Once a commitment is activated, the user cannot change, weaken, pause, override, or cancel its restrictions until the commitment reaches its persisted expiration timestamp.

## Download
- **Direct APK Download**: [Download Nerd-latest.apk](https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk) *(starts downloading immediately on phone or desktop)*
- **All Releases & SHA-256 Checksums**: [GitHub Releases](https://github.com/realmadede/Nerd/releases)
- Every tagged release (`v*`) automatically builds the APK and publishes `Nerd-latest.apk` and `SHA256SUMS.txt` via [.github/workflows/release.yml](.github/workflows/release.yml).

## Design & Attribution
- Visual direction and UI craft follow **Unslop** by Damir Sokolovsky (`@heydamir`, CC-BY-4.0): matte graphite dark / warm paper light palettes, quiet neutral chrome, single accent, dot-matrix tabular numerals, and native Jetpack Compose AGSL Liquid Glass surfaces (API 33+ with frosted fallback on API 26–32).
- 100% local storage (Room + DataStore) with zero accounts and zero telemetry. Onboarding collects only your local display name.

## Key Features

- **Dynamic Application Selection**: Discovers eligible launcher applications dynamically via Android `PackageManager` (`<queries>`). No apps are hardcoded or pre-selected. Essential system, Settings, dialer, emergency, and home launcher apps are automatically excluded.
- **Independent Daily Limits**: 30–120 minutes per selected application at 1-minute precision. Limits apply independently per app; unused minutes expire at midnight and never accumulate.
- **Immutable Commitment Lifecycle**: `DRAFT` -> `VALIDATION` -> `ACTIVE` -> `EXPIRED` -> new commitment. Minimum 14 consecutive days (30 days default, custom durations supported). All 14 prohibited mutations are rejected by `CommitmentEngine` as well as absent from the UI.
- **Native Device Owner Enforcement**: Uses `DevicePolicyManager.setPackagesSuspended()` and `setUninstallBlocked()`, verified against Android system state before reporting protection active. Refuses activation if Device Owner or required checks fail.
- **Tamper-Resistant Timekeeping & Daily Reset**: Uses `SystemClock.elapsedRealtime()` deltas and persisted time anchors (`TimeIntegrityEngine`) plus the frozen activation timezone (`DailyResetEvaluator`) so changing the phone clock or timezone cannot grant early unlocks or double resets.
- **Offline & Integrity-Protected Persistence**: Room transactional database + Android Keystore `HmacSHA256` integrity signing + fail-closed recovery markers. Zero `INTERNET` permission, zero ads, zero telemetry, zero cloud services.
- **Post-Day-14 Observational Adaptive Analysis**: Unlocks after 14 elapsed days to report usage trends, peak distraction hours, exhaustion rates, and next-commitment recommendations without ever weakening the active commitment.

## Module Architecture

| Module | Type | Responsibility |
|---|---|---|
| `:app` | Android App | Jetpack Compose UI, Hilt DI, Navigation, Manifest |
| `:commitment` | Kotlin JVM | `CommitmentEngine`, immutability rules, `TimeIntegrityEngine`, `DailyResetEvaluator` |
| `:enforcement` | Android Lib | `CommitmentDeviceAdminReceiver`, `DeviceOwnerController`, `EnforcementCoordinator` |
| `:usage` | Android Lib | `InstalledAppDiscovery`, `UsageSessionAccumulator`, `UsageStatsTracker`, `ForegroundMonitorService`, optional `CommitmentAccessibilityService` |
| `:scheduler` | Android Lib | `ReconciliationWorker`, `CommitmentScheduler`, `BootAndTimeReceiver`, `MidnightResetReceiver` |
| `:persistence` | Android Lib | Room `CommitmentDatabase`, DAOs, `CommitmentRepository`, `AppPreferencesDataStore` |
| `:analytics` | Kotlin JVM | `AdaptiveAnalysisEngine` (post-Day-14 observational insights & recommendations) |
| `:security` | Android Lib | `KeystoreIntegrityManager` (Android Keystore HMAC), `PolicyVerifier` |

## Build & Installation

### Prerequisites
- JDK 17+ (tested on Gradle 9.8.1)
- Android SDK Platform 36 (`compileSdk = 36`, `minSdk = 26`)
- ADB (`platform-tools`) for Device Owner provisioning

### Build & Run Tests
```bash
# Run all JVM unit & acceptance tests
./gradlew testDebugUnitTest :commitment:test :analytics:test

# Build debug APK
./gradlew :app:assembleDebug

# Install on connected Android device
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Provision Device Owner
See [docs/PROVISIONING.md](docs/PROVISIONING.md) for complete step-by-step Device Owner setup.

## Documentation
- [Device Owner Provisioning Guide](docs/PROVISIONING.md)
- [Security Model & Known Android Limitations](docs/SECURITY_AND_LIMITATIONS.md)
- [Device Recovery Procedure](docs/RECOVERY.md)
- [Permissions & Privileged Capabilities](docs/PERMISSIONS.md)
- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Terms of Service](docs/TERMS_OF_SERVICE.md)
- [Licensing & Dependency Audit](docs/LICENSES.md)

## License
Licensed under **GPL-3.0-or-later**. See [LICENSE](LICENSE) and [docs/LICENSES.md](docs/LICENSES.md).

---

### Support Nerd
If you find **Nerd** useful for protecting your focus, time, and habits, please consider giving the repository a **Star on GitHub**:

[![Star on GitHub](https://img.shields.io/github/stars/realmadede/Nerd?style=social)](https://github.com/realmadede/Nerd)

Built by **Bagomwa Raphael**.

