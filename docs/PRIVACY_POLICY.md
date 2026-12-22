# Privacy Policy — Nerd

**Effective Date:** December 21, 2026

**Nerd** is a source-available, local-first Android application built by Bagomwa Raphael. Its source code is licensed under the PolyForm Noncommercial License 1.0.0. Your privacy is enforced by architecture, not just by policy.

## 1. Data Stored Locally on Your Device
All information you enter or generate inside Nerd is stored exclusively on your Android device using local Room (SQLite) and DataStore storage:
- Your optional local display name (stored in uppercase; editable anytime in *System*)
- Active and past Shield commitment rules, blocked websites, lockdown schedules, daily app usage counters, and hourly session records
- Focus Mode sessions (Timer, Pomodoro, Stopwatch), To-Do tasks, and Daily Habits
- Expense entries (with past-date calendar history), income entries, monthly budgets, and tracked subscriptions (including 7-day and 3-day reminder states)

## 2. Zero Accounts, Zero Telemetry, Zero Ads
- Nerd does **not** require an account or sign-in.
- Nerd does **not** collect analytics, crash reports, device IDs, advertising IDs, or behavioral telemetry.
- Nerd does **not** include any third-party advertising, analytics, or cloud SDKs.
- Android cloud auto-backup is explicitly disabled (`android:allowBackup="false"`) so your data is never silently uploaded.

## 3. GitHub Releases Update Check
The `INTERNET` permission is used solely to query public release metadata and download signed APK updates from `https://github.com/realmadede/Nerd` (silently on app launch and when you tap **Check** in *System → Software updates*). No personal data, usage data, or device identifiers are ever sent. Downloaded APKs are verified against GitHub's SHA-256 asset digest before installation.

## 4. Universal Cloud Drive Sync & Scheduled Auto-Sync (User-Controlled)
When you choose to link a Drive folder in *System → Encrypted backup & Drive sync*, Nerd uses Android's built-in Storage Access Framework (SAF) to write an **AES-256-GCM passphrase-encrypted** `.nerdbackup` file to the provider you pick (Google Drive, OneDrive, Samsung, Nextcloud, Proton Drive, Dropbox, or local storage). If you opt in to scheduled Auto-Sync (`24h`, `7d`, or `30d`), your backup passphrase is wrapped locally using hardware-backed `AndroidKeyStore` AES-256-GCM so background sync can run unattended and is wiped immediately if you turn Auto-Sync off. Nerd never accesses your cloud credentials or reads other files.

## 5. Permissions
Every Android permission used by Nerd is documented in [docs/PERMISSIONS.md](PERMISSIONS.md) and used strictly for local functionality.

## 6. Your Control & Contact
You can export encrypted backups or cryptographically sealed PDF financial statements anytime, or permanently delete all local data by uninstalling Nerd. For questions or feedback, email [bagomwaraphael@gmail.com](mailto:bagomwaraphael@gmail.com).
