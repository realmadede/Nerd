# Terms of Service — Nerd

**Effective Date:** December 21, 2026

## 1. Open-Source License
**Nerd** is free, open-source software licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**. You may inspect, modify, and redistribute the source code under the terms of the [LICENSE](../LICENSE).

## 2. Voluntary Immutable Commitments
Nerd enforces user-defined application limits on standard Android devices (via Usage Access + Accessibility Service) and optionally via Android **Device Owner** (`DevicePolicyManager`) policies:
- You choose the applications, daily allowances (30–120 minutes), optional blocked websites and lockdown windows, and commitment duration (minimum 14 consecutive days).
- Once activated, Nerd intentionally prohibits editing, pausing, cancelling, or bypassing restrictions until the commitment reaches its persisted expiration timestamp.
- You are solely responsible for reviewing your selections before activating a commitment. Essential phone calls, emergency dialing, and Android Settings are never disabled by Nerd.

## 3. Recovery Responsibility
If you provision optional Device Owner privileges via ADB, Nerd gains OS-level suspension and uninstall-lock capabilities. In the event of a genuine technical failure, follow the documented recovery steps in [docs/RECOVERY.md](RECOVERY.md). Factory reset via Android Recovery always remains an OS-level recovery path.

## 4. No Warranty
In accordance with the GNU GPL v3.0, Nerd is provided **"AS IS"**, without warranty of any kind, express or implied. The author and contributors are not liable for any damages, data loss, or missed notifications arising from the use of app restrictions, Do Not Disturb mode, subscription reminders, or local financial tracking.

## 5. Local Financial Tracking Disclaimer
Nerd's Expenses Tracker, quantitative forecasts, subscription reminders, and exported PDF statements are personal local tools and do not constitute financial, tax, or accounting advice.
