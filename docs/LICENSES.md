# Licensing & Third-Party Dependency Audit

## Project License: GPL-3.0-or-later

**Nerd** is licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**.

### Rationale
- **OSI-approved strong copyleft**: Guarantees that the enforcement engine, integrity checks, and any derivative forks remain genuinely open source, auditable, and free from proprietary lock-in, hidden ads, or closed-source bypasses.
- **Compatible with Apache-2.0**: All AndroidX, Kotlin, Jetpack Compose, Room, DataStore, WorkManager, Hilt, Biometric, and Coroutines dependencies are licensed under Apache-2.0, which is one-way compatible with GPL-3.0-or-later.

## Design Attribution
- UI craft and visual discipline follow **Unslop** by Damir Sokolovsky (`@heydamir`, licensed under **CC-BY-4.0**).
- Typography uses **Plus Jakarta Sans** (SIL Open Font License 1.1).

## Dependency License Inventory

| Dependency | License | Purpose |
|---|---|---|
| Kotlin Standard Library & Coroutines (`org.jetbrains.kotlin`, `org.jetbrains.kotlinx`) | Apache-2.0 | Language runtime and structured concurrency |
| AndroidX Core, Lifecycle, Activity, Navigation (`androidx.*`) | Apache-2.0 | Core Android KTX, ViewModel, Navigation |
| Jetpack Compose & Material 3 (`androidx.compose.*`) | Apache-2.0 | Declarative native UI |
| AndroidX Room (`androidx.room.*`) | Apache-2.0 | Structured transactional SQLite persistence (v4) |
| AndroidX DataStore (`androidx.datastore.*`) | Apache-2.0 | Preferences storage |
| AndroidX WorkManager (`androidx.work.*`) | Apache-2.0 | Periodic, boot, and subscription reminder jobs |
| AndroidX Biometric (`androidx.biometric:biometric`) | Apache-2.0 | Local PIN / biometric lock for Expenses tab |
| Dagger Hilt (`com.google.dagger:hilt-*`, `androidx.hilt:*`) | Apache-2.0 | Dependency injection |
| AndroidLiquidGlass Backdrop (`io.github.kyant0:backdrop`) | Apache-2.0 | Real-time optical backdrop refraction & Liquid Glass lens rendering |
| JUnit 4 (`junit:junit`) | EPL-1.0 | Unit testing (test-only) |
| AndroidX Test & Espresso (`androidx.test.*`) | Apache-2.0 | Instrumentation testing (test-only) |
| Robolectric (`org.robolectric:robolectric`) | MIT | Local JVM Android unit testing (test-only) |

No proprietary blocking SDKs, advertising SDKs, analytics trackers, or closed-source binaries are included.
