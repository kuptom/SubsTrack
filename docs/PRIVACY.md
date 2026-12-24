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

SubsTrack offers two separate backup mechanisms — they behave differently:

### In-app JSON export (user-initiated)

The optional JSON backup/export feature creates a file that **you choose to
save** (e.g. to local storage or your own cloud drive). SubsTrack itself never
transmits or uploads this file anywhere.

- The export file is **plain JSON by default**. You can optionally enable
  password encryption on export: the file is then encrypted with
  **AES-256-GCM**, with the key derived via **PBKDF2-HMAC-SHA256
  (210 000 iterations)** from a random salt. The password is never stored by
  the app and cannot recover the file if forgotten — a wrong password is
  indistinguishable from a corrupted file.
- Without encryption, the file contains a **SHA-256 checksum** used only for
  integrity verification on import (it is not a security feature and provides
  no confidentiality).
- Treat the export file the same way you would treat the data on the device —
  or use the encryption option if you store it in a cloud drive.

### Android system backups (automatic, OS-level)

The Android operating system can back up app data on its own. SubsTrack
configures this behavior explicitly:

- **Cloud backup (e.g. Google Drive / D2D cloud): disabled.** The app's backup
  rules exclude the database, shared preferences, and app files from cloud
  backups, so user data is never uploaded to a cloud service by the system.
- **Device-to-device transfer: enabled.** When setting up a new phone, Android
  can transfer app data directly between the two devices over a local
  connection. This transfer never goes through any server.
- If you use device-to-device transfer, note that the transferred data is
  stored in readable form on the new device — as with any app data on a device.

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