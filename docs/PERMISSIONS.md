# Android Permissions & Privileged Capabilities

Every permission and capability declared in `app/src/main/AndroidManifest.xml` is listed below with its exact purpose.

| Permission / Capability | Required? | Purpose |
|---|---|---|
| `BIND_DEVICE_ADMIN` (`CommitmentDeviceAdminReceiver`) | **Yes (Device Owner)** | Core OS-level enforcement: `DevicePolicyManager.setPackagesSuspended()` and `setUninstallBlocked()`. |
| `PACKAGE_USAGE_STATS` | **Yes** | Queries `UsageStatsManager.queryEvents()` to measure active foreground usage of selected apps without counting background execution. |
| `RECEIVE_BOOT_COMPLETED` | **Yes** | Triggers `BootAndTimeReceiver` after device reboot to recover monitoring and reconcile time anchors/suspensions. |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE` | **Yes** | Runs `ForegroundMonitorService` during active commitments for prompt limit enforcement and screen on/off responsiveness. |
| `POST_NOTIFICATIONS` | Recommended (API 33+) | Displays the persistent low-priority foreground service notification required by Android. |
| `SCHEDULE_EXACT_ALARM` | Recommended | Schedules `MidnightResetReceiver` at exact local midnight in the commitment's frozen timezone (gracefully falls back to inexact `setAndAllowWhileIdle` if revoked). |
| `<queries>` (`MAIN/LAUNCHER`, `MAIN/HOME`, `DIAL`) | **Yes** | Minimal Android 11+ package visibility to discover user-launchable apps dynamically and identify default home/dialer apps for safety exclusion. |
| `BIND_ACCESSIBILITY_SERVICE` (`CommitmentAccessibilityService`) | **Optional** | Supplementary detector for lower-latency foreground transitions and observing blocked launch attempts for post-Day-14 analytics. Never required for core enforcement. |
| `ACCESS_NOTIFICATION_POLICY` | **Optional (Focus Mode)** | Enables automatic Do Not Disturb (DND) when a Focus Mode session starts and restores the user's prior interruption filter when it ends. |
| `INTERNET` | **Opt-in Update Check Only** | Used strictly when the user manually taps **Check** in *System -> Software updates* to query GitHub Releases. Zero telemetry, zero accounts, zero background network calls. |
