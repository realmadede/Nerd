# Licensing & Third-Party Dependency Audit

## Project License: PolyForm Noncommercial License 1.0.0

Nerd's source code is licensed under the **PolyForm Noncommercial License 1.0.0** (`PolyForm-Noncommercial-1.0.0`). This is a source-available license, not an OSI-approved open-source license. It permits noncommercial purposes as described by the license; other purposes require separate permission from the licensor.

Third-party dependencies and assets retain their own licenses and notices. The project's license does not replace or relicense those components; consult their terms before redistribution.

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

No proprietary blocking SDKs, advertising SDKs, analytics trackers, or closed-source binaries are included. This inventory is informational and does not change the terms of the project or third-party licenses.
