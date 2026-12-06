<p align="center">
  <img src="../app/src/main/res/drawable-nodpi/pumpitapp_wordmark.png" alt="PumpItApp" width="320">
</p>

# User Guide — PumpItApp

Version 26.12.002 | [Italiano](user_guide_it.md) | [Project](../README.md)

## 1. Purpose

PumpItApp is a free, independent Android app for viewing insulin pump and continuous glucose monitoring (CGM) data retrieved from Tandem Source. It helps users retrospectively explore recorded data and available pump, sensor and infusion-set information, with a focus on European Tandem t:slim X2 users.

It is not an official Tandem application, does not control insulin delivery and does not change therapy settings. Do not use it for treatment decisions, real-time alarms or emergencies. Data may be incomplete or stale. Compatibility with every device and account is not established. For architecture, source code and compilation, see the [README](../README.md).

## 2. Installation and first sign-in

1. Open [GitHub Releases](https://github.com/ddamT3/PumpItApp/releases) and download the official APK for the desired version. Android 10 or later is required.
2. Open the APK and follow Android's prompts. If required, temporarily authorize installation from the selected source.
3. Start PumpItApp and sign in with your own Tandem Source credentials.
4. Keep the existing installation when updating. Do not uninstall merely to bypass a signing mismatch: local data may be lost.

## 3. Login

| Control | Function |
| --- | --- |
| Email / Password | Credentials for your own Tandem Source account. |
| Eye icon | Show or hide the password. |
| Remember me | Retains credentials for future sign-ins using protected storage. Disable if you do not want them retained. |
| Load data automatically at startup | Starts data loading at launch according to sign-in preferences; an authorized session is required. |
| Sign in | Starts authentication; Loading... indicates an active operation. |
| Exit | Closes the app without intentionally deleting cache or preferences. |
| User Guide | Opens this guide in the browser, with Italiano or English selection. |
| Report Issue | Displays a privacy warning and opens public GitHub forms. |
| Advanced debug | Opens Monitor for diagnostics and cache export. |

Use the bottom navigation to switch between Dashboard, Calendar, Pump, Sensor Set and Login. Login has a green dot after successful authentication and red after failure; Dashboard has a green dot for Data Updated; Sensor Set has a red dot for the warnings described below. These are not medical alarms. Android Back requests application exit, subject to active-operation guards and normal keyboard/dialog handling.

## 4. Dashboard

The red center line identifies the time represented by the upper table.

| Field | Meaning |
| --- | --- |
| Day / Hour | Cursor date and time. |
| Event | Device event associated with the cursor time. |
| CHO | Recorded carbohydrates. |
| CGM | Available glucose value at the cursor. |
| IOB | Insulin on board reported/derived from available data. |
| Basal | Basal rate reported by available data. |
| Bolus | Recorded bolus near the cursor. |

- Left/right arrows beside each field: navigate to the previous/next relevant time for that field.
- 3h, 6h, 12h, 24h, 36h buttons: change the visible time span.
- Horizontal drag: move the timeline while keeping the center cursor fixed; the window and upper table update on release. Newly exposed areas may be empty during dragging.
- Refresh icon: requests a current data update.
- TIME marker, when present: tap to inspect the time event detail; Close dismisses the dialog.

The chart includes IOB, CGM, BASAL and EVENT lanes, bolus and carbohydrate markers, and available user modes (Normal, Sleep, Exercise, Eating Soon). A missing value does not mean zero. Last data is the latest timestamp of the Dashboard dataset, not the server upload time.

| Status | Meaning |
| --- | --- |
| Data Updated (green) | Validated current acquisition published. |
| Data Cached (red) | Saved local data, potentially stale. |
| Historical (orange) | Temporary historical dataset. |

## 5. Calendar

- Previous month / Next month: arrows change the displayed month.
- Start: returns the calendar to the month of the selected date.
- Tap a day to apply it immediately. No separate confirmation button is required; future dates cannot retrieve future data.
- Selected date shows the chosen day. Dots identify dates available in the active dataset, with color matching its status.
- Download events JSON: requests export of pump events for the selected window.

The acquisition window is seven days; historical requests do not replace the saved current dump.

## 6. Pump

This page displays available pump settings for inspection only.

| Control | Function |
| --- | --- |
| General | Available general settings, Control-IQ, alerts and reminders. |
| Named profile tabs | Inspect individual profiles; the dot identifies the active one. |
| Up/down section arrows | Expand or collapse supported sections. |
| Download settings JSON | Exports pump settings. |
| Retry | Retries loading after an error, when available. |

Data source indicates available origin and timestamp. Selecting a tab does not change the active pump profile.

## 7. Sensor Set

Displays available sensor, infusion-set, remaining insulin and battery information. Estimated sensor session end is not a sensor-native expiry measurement.

- Sync with Android calendar: enables optional sensor and infusion-set reminder synchronization; grant the requested permissions and use a writable calendar. Events are created or refreshed after the next successful current update.
- Disabling synchronization removes events managed by PumpItApp. Android Calendar delivers notifications.
- Export Sensor Set JSON: saves the information displayed on this page.
- Dates due today or overdue and remaining insulin at or below 20 U are red and bold. The red Sensor Set dot indicates at least one of these warnings.

Reminders are not safety alarms.

## 8. Application updates

On Login:

| Control | Function |
| --- | --- |
| REV | Installed version. |
| Auto update | Enables automatic new-release checks, at most once per day; does not install automatically. |
| Check update | Manual check, available when Auto update is off and no update operation is active. |
| Download / Install | Opens available release details; Install indicates the file is ready. |
| Download APK | Downloads the displayed release APK. |
| Cancel download | Stops the download. |
| Install APK | Requests installation through Android. |
| Close | Dismisses the dialog when allowed. |

Read release notes. Installation always requires user action. Do not uninstall the application to bypass a signing error.

## 9. Advanced debug / Monitor

This page is primarily for technical troubleshooting.

| Control | Function |
| --- | --- |
| Export current cache | Exports the current generation as ZIP after authentication and account matching. |
| Enable memory profiler | Enables memory diagnostic sampling; displayed samples are historical when disabled. |
| Export CSV | Exports available diagnostic tracking and statistics. |
| Export crash report | Exports the available crash report. |
| Reset statistics | Requests confirmation before clearing diagnostic statistics and CSV history, not health-data cache. |
| Reset / Cancel | Confirms or cancels diagnostic reset. |
| Exit | Returns to Login; unlike Android Back. |

The page also shows device memory, application heap, sampled peaks, recent events and completed phases. Sampled peaks are observations, not absolute bounds.

## 10. Exports, privacy and support

Exports are saved under Download/PumpItApp. Masked filenames do not anonymize contents: ZIP and JSON files may contain medical data and identifiers. Never publish them. Do not share credentials, cache files, personal screenshots or unreviewed logs.

For sign-in problems check connectivity and credentials; for missing data check status and retry refresh; for missing reminders check permissions, calendar availability and the next successful update. On Login use Report Issue, read the warning, then Open GitHub to open Bug Report or Feature Request forms. A GitHub account is required; issues are public. Include only app version, Android version, device model and reproducible description without personal data. The app does not automatically submit data.

See [known limitations](known_limitations.md).
