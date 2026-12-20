# Nerd — Personal Commitment Blocker

A fully open-source (`GPL-3.0-or-later`), local-first, native Android discipline instrument built in Kotlin and Jetpack Compose. **Nerd** enforces user-defined immutable application limits via Android **Device Owner** (`DevicePolicyManager`), paired with a **Focus Mode + To-Do** timer with automatic **Do Not Disturb**, a 6-currency **Expenses Tracker** (`TZS` default), and an opt-in GitHub Releases **Update Handler**.

> **Core Product Principle**
> Once a commitment is activated, the user cannot change, weaken, pause, override, or cancel its restrictions until the commitment reaches its persisted expiration timestamp.

## Download
- **Latest APK (GitHub Releases)**: [Download Nerd APK](https://github.com/realmadede/Nerd/releases/latest)
- Every tagged release (`v*`) automatically builds the APK and publishes `SHA256SUMS.txt` via [.github/workflows/release.yml](.github/workflows/release.yml).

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
- [Licensing & Dependency Audit](docs/LICENSES.md)

## License
Licensed under **GPL-3.0-or-later**. See [LICENSE](LICENSE) and [docs/LICENSES.md](docs/LICENSES.md).
