# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.1.0] - 2026-12-24

### Added
- Optional password encryption for JSON backup export: AES-256-GCM with
  PBKDF2-HMAC-SHA256 key derivation (210 000 iterations, random 16-byte salt
  and 12-byte IV per export). Self-describing envelope; a wrong password is
  indistinguishable from a corrupted file (AEAD). The password is never
  persisted or logged. Plaintext export remains the default.
- Clear event history action (Settings > Event history) with confirmation
  dialog; localized in all 6 locales.
- Tests: BackupCryptoTest (11), BackupCryptoKatTest (6 — PBKDF2/Base64 known
  answer vectors, iteration bounds), ClearEventHistoryTest.

### Fixed
- Lint: LocalContextGetResourceValueCall suppressed in event callbacks
  (BackupScreen, EventHistoryScreen) per project convention.
- Missing event_history_clear/clear_confirm/cleared translations added for
  German, Italian, Polish and Hungarian.

### Changed
- Documentation (README, PRIVACY, store listings, ARCHITECTURE) updated to
  describe optional backup encryption and the event history clear action.

## [1.0.3] - 2026-12-24

### Fixed
- Notification reminder texts now match the actual days remaining:
  "ends today" only when daysLeft == 0, new "soon" plurals for 1–6 days,
  dedicated text for expired subscriptions and for periodic reminders
  (no expiry date). New strings in all 6 locales, verified on device.
- Czech 'many' quantity item added to snackbar_snoozed_days and
  notification_message_soon plurals — lint MissingQuantity resolved.

### Changed
- Settings: About card now shows author attribution ("Created and
  maintained by Tomáš Kupec" + "Open-source software · MIT License"),
  localized in all 6 locales.
- Unified project presentation under the author attribution
  SubsTrack by Tomáš Kupec.

### Added
- Unit tests for the reminder-template decision table and notification
  message resources (NotificationReminderTemplateTest,
  NotificationMessageResourcesTest).

## [1.0.2] - 2026-12-22

### Changed
- Privacy: cloud backup is now explicitly disabled (database, shared
  preferences and files are excluded from Android cloud backup); device-to-
  device transfer remains available. README and docs/PRIVACY.md updated to
  describe the actual backup behaviour.
- Dashboard: clearer cost labelling — "Incurred so far" vs "Projected to
  period end"; "All time" note clarifies the methodology. Exchange rate
  cards are marked as indicative, user-maintained rates with the date of
  the last change.
- minSdk raised from 21 to 24 (required by current AndroidX/Compose);
  targetSdk and compileSdk raised to 37.
- Dependencies updated: Gradle 9.9.4, AGP 9.5.3, Kotlin 2.3.21,
  KSP 2.3.16, Compose BOM 2026.12.00, Room 2.8.5, WorkManager 2.12.0,
  Gson 2.15.0.

### Fixed
- Invalid vector pathData in service icons (lint InvalidVectorPath) —
  icons render correctly again.
- CI: lint is now blocking (lintDebug no longer continue-on-error);
  assembleRelease added to the release pipeline.

### Added
- docs/API.md and docs/ARCHITECTURE.md rewritten for database v21,
  subscription_events history and the new status model.
- 31 unit tests for DST/timezone handling and dashboard aggregation
  (685 tests total, all passing).
- docs/REPRODUCIBLE_BUILD.md — reproducible build & verification guide.
- Manual test checklist in docs/DEVELOPMENT.md (reminders, Doze,
  timezone changes, DB migrations).

## [1.0.1] - 2026-12-21

### Fixed
- Share app link now points to the project page on GitHub
  (github.com/kuptom/SubsTrack) instead of the dead central-F-Droid URL.
- Share description no longer references F-Droid (updated in all 6 locales).

## [1.0.0] - 2026-12-18

### Added
- Initial release.