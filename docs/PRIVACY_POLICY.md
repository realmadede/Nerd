# Privacy Policy — Nerd

**Effective Date:** December 20, 2026

Nerd is a 100% open-source, local-first Android application. Your privacy is enforced by architecture, not just by policy.

## 1. Data Stored Locally on Your Device
All information you enter or generate inside Nerd is stored exclusively on your Android device using local Room (SQLite) and DataStore storage:
- Your optional local display name (entered during onboarding)
- Active and past app commitment rules, daily app usage counters, and audit logs
- Focus Mode sessions, To-Do tasks, and daily habits
- Expense entries, income entries, monthly budgets, and recurring bills

## 2. Zero Accounts, Zero Telemetry, Zero Ads
- Nerd does **not** require an account or sign-in.
- Nerd does **not** collect analytics, crash reports, advertising IDs, or behavioral telemetry.
- Nerd does **not** include any third-party advertising or tracking SDKs.
- Cloud backup is explicitly disabled (`android:allowBackup="false"`) so your data is never silently uploaded.

## 3. Optional User-Initiated Network Activity
Nerd makes **zero** background network requests. The `INTERNET` permission is used solely when you manually tap **Check** or **Install update in-app** in *System -> Software updates* to fetch public release metadata and APK files from `https://github.com/realmadede/Nerd`.

## 4. Permissions
Every Android permission used by Nerd (Device Owner, Usage Access, Do Not Disturb Policy, Notifications, Exact Alarms, Optional Accessibility, and Install Packages) is documented in [docs/PERMISSIONS.md](PERMISSIONS.md) and used strictly for local functionality.

## 5. Your Control
You can export your financial/focus records as an AES-256-GCM password-encrypted `.nerdbackup` file or native PDF report at any time, or wipe all local data by uninstalling Nerd (or factory-resetting the device when Device Owner is active).
