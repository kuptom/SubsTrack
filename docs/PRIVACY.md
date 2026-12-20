# SubsTrack — Privacy Policy

**Last updated: 2026-06-01**

## Summary

SubsTrack does **not** collect, transmit, or share any personal data.
The app works completely offline. All data stays on your device.

## Data Collection

SubsTrack collects **no data** of any kind:

- No analytics or telemetry
- No crash reporting services
- No advertising SDKs
- No tracking or profiling
- No account or sign-in required

## Data Storage

All subscription data (names, costs, dates, reminders) is stored locally on
your device in a private Room (SQLite) database. The data is protected by
standard Android application sandboxing and is never synced to any cloud
service or external server.

## Network Access

SubsTrack makes **no network calls**. The app has no internet permission
requirements for its core functionality and communicates with no servers.

## Backup & Restore

The optional JSON backup/export feature creates a file that you choose to
save. SubsTrack itself never transmits or uploads this file anywhere.

## Permissions

| Permission | Purpose |
|-----------|---------|
| `POST_NOTIFICATIONS` | Subscription renewal reminders |
| `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` | Precise reminder scheduling |
| `RECEIVE_BOOT_COMPLETED` | Restore reminders after device restart |

No permissions related to contacts, location, camera, microphone, or files
outside the app sandbox are requested.

## Third-Party Services

SubsTrack contains no third-party SDKs that collect data. It is built with
open-source libraries (Jetpack Compose, Room, WorkManager, Gson) that run
entirely offline.

## Children

The app collects no data from any user, including children.

## Changes to This Policy

Any changes to this privacy policy will be published in this file and noted
in the [CHANGELOG](../CHANGELOG.md).

## Contact

For privacy questions or concerns, please open an issue on the project's
GitHub repository.