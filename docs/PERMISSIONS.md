# Android Permissions & Privileged Capabilities

Every permission and capability declared in `app/src/main/AndroidManifest.xml` is listed below with its exact purpose in **Nerd**.

| Permission / Capability | Required? | Purpose |
|---|---|---|
| `PACKAGE_USAGE_STATS` | **Yes** | Queries `UsageStatsManager.queryEvents()` to measure active foreground usage of selected apps without counting background execution. |
| `BIND_ACCESSIBILITY_SERVICE` (`CommitmentAccessibilityService` / "Nerd Shield") | **Required to activate (Standard Mode)** | Powers no-ADB real-time enforcement: live monotonic foreground tracking, instant `TYPE_ACCESSIBILITY_OVERLAY` blocking when daily limits or lockdown/Focus windows trigger, browser website blocking (Chrome, Brave, Edge, Firefox, Samsung Internet, Opera), the optional 10-second Mindful Pause, and the Settings guard blocking Force stop / Uninstall / Deactivate screens while a commitment runs. |
| `BIND_NOTIFICATION_LISTENER_SERVICE` (`BlockedAppNotificationListenerService`) | **Optional (Strict Shield)** | When enabled in *System → Controls & privacy*, silently cancels notifications and inline quick-reply banners from apps that are currently locked by Nerd until the midnight reset. |
| `BIND_DEVICE_ADMIN` (`CommitmentDeviceAdminReceiver` with `<force-lock />`) | **Required to activate (Standard Mode) & Optional Device Owner** | On standard installs, active Device Admin prevents ordinary uninstallation while a commitment is running (released automatically at expiration) and powers Bedtime Lock via `DevicePolicyManager.lockNow()`. Optional ADB **Device Owner** provisioning adds OS-level `setPackagesSuspended()`, `setUninstallBlocked()`, and managed Chrome URL policies. |
| `RECEIVE_BOOT_COMPLETED` | **Yes** | Triggers `BootAndTimeReceiver` after device reboot to recover monitoring, time anchors, midnight resets, and subscription reminders. |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE` | **Yes** | Runs `ForegroundMonitorService` (5-second limit enforcement loop) and `FocusTimerService` (persistent Focus/Pomodoro countdown & DND). |
| `POST_NOTIFICATIONS` | Recommended (API 33+) | Displays foreground service status notifications, Focus/Pomodoro completion alerts, and offline 7-day / 3-day subscription renewal reminders. |
| `SCHEDULE_EXACT_ALARM` | Recommended | Schedules `MidnightResetReceiver` at exact local midnight in the commitment's frozen timezone (gracefully falls back to inexact `setAndAllowWhileIdle` if revoked). |
| `ACCESS_NOTIFICATION_POLICY` | **Optional (Focus Mode)** | Enables automatic Do Not Disturb (DND) when a Focus Mode session starts and restores your prior interruption filter when it ends. |
| `VIBRATE` | **Optional** | Tactile haptic feedback on Focus/Pomodoro timer completion and interactive ruler scrubbing. |
| `<queries>` (`MAIN/LAUNCHER`, `MAIN/HOME`, `DIAL`, `SHOW_ALARMS`, Settings/installer packages) | **Yes** | Minimal Android 11+ package visibility to discover user-launchable apps dynamically, identify default home/dialer/system-alarm apps for safety exclusion, and read localized Settings guard strings. |
| `INTERNET` | **Update Check Only** | Used strictly to fetch public release metadata and signed APK files from `https://api.github.com/repos/realmadede/Nerd/releases/latest` (automatic background check on launch or manual check in *System → Software updates*). Zero telemetry, zero user identifiers, zero accounts. |
| `REQUEST_INSTALL_PACKAGES` | **Optional (In-App Updates)** | Allows Nerd to hand a SHA-256-verified release APK directly to Android's system PackageInstaller via `FileProvider`. |
