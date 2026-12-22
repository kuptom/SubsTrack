# SubsTrack

### by Tomáš Kupec

**Your subscriptions. Your contracts. Your control.**

SubsTrack is a private, offline-first Android application for managing subscriptions, recurring costs and contract renewals. It keeps everything on your device — no cloud, no account, no tracking, no ads.

- **Privacy first** — all data is stored locally; no analytics, no telemetry
- **Subscription & contract management** — fixed-duration and indefinite contracts
- **Renewal & expiration reminders** — with snooze, prolong and cancel actions
- **Multi-currency support** — CZK, EUR, USD, GBP, PLN, CHF, HUF
- **Backup & restore** — JSON export/import with checksum
- **Open source** — MIT License

![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?logo=kotlin&logoColor=white)
![Android](https://img.shields.io/badge/Android-5.0%2B-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue.svg)
![Platform](https://img.shields.io/badge/Platform-Android%20API%2024%20to%2037-brightgreen)
[![F-Droid repository](https://img.shields.io/badge/F--Droid-custom%20repo-1EBD6A?logo=fdroid&logoColor=white)](https://github.com/kuptom/substrack-fdroid)

## Install

SubsTrack is distributed via the developer's **custom F-Droid repository**.
The app is **not (yet) listed** on the official [F-Droid repository](https://f-droid.org/).

### Add the repository to F-Droid

**QR code** — scan it in F-Droid → Settings → Repositories → Add repository → scan QR:

<img src="docs/fdroid/qr-fdroid.png" width="200" alt="QR code for adding the SubsTrack F-Droid repository" />

**Or manually:**

1. Open **F-Droid** → **Settings** → **Repositories** → **Add repository**
2. Enter the URL:

   ```
   https://kuptom.github.io/substrack-fdroid/fdroid/repo/
   ```

3. When prompted, confirm the repository signing key fingerprint:

   ```
   49:DD:55:E5:95:FB:BB:B8:EF:6C:82:60:FC:B3:23:CD:09:69:8C:48:60:CC:64:9A:9A:C1:0A:54:37:8D:9E:15
   ```

Once added, **updates are delivered automatically** through F-Droid like any other app.

The repository is hosted on GitHub Pages: [github.com/kuptom/substrack-fdroid](https://github.com/kuptom/substrack-fdroid)

## Screenshots

<div align="center">

<img src="docs/screenshots/demo.gif" width="290" alt="SubsTrack app tour (dark theme): dashboard with yearly totals, subscription list, service picker, add-subscription form, subscription actions, and appearance & language settings" />
&nbsp;&nbsp;&nbsp;
<img src="docs/screenshots/demo-light.gif" width="290" alt="SubsTrack app tour (light theme): dashboard with yearly totals, subscription list, service picker, add-subscription form, subscription actions, and appearance & language settings" />

*Dark & light theme · Dashboard with yearly totals · Subscription list · Service picker · Quick-add form · Subscription actions · Appearance & language settings*

</div>

## Features

- **Subscription Management** — Add, edit, suspend, or terminate subscriptions with name, cost, payment frequency, and currency
- **Dashboard** — Horizontally-scrolling yearly/monthly/weekly summaries grouped by currency, with accrued and predicted cost per period
- **Multi-Currency Support** — Track in CZK, EUR, USD, GBP, PLN, CHF, or HUF with per-currency totals and configurable exchange rates
- **Smart Notifications** — One configurable reminder per subscription (N days before expiry, at a chosen hour) with snooze, prolong, and cancel actions from the notification panel; a 12-hour WorkManager fallback re-checks alarms lost to reboot/Doze
- **Flexible Reminders** — Per-subscription lead time and reminder hour; indefinite contracts can additionally get periodic reminders every N days/weeks/months/years anchored on the start-date anniversary
- **Prolongate-Until Flow** — Extend a contract by a chosen period directly from a subscription or its notification
- **24 Predefined Services** — Quick-add popular services (Netflix, Spotify, YouTube, etc.) with built-in icons; custom emoji icons supported
- **Contract Duration Types** — Fixed-duration contracts (days, months, years, specific date) and indefinite subscriptions
- **Sorting & Filtering** — Sort by name, price, frequency, or expiry date (indefinite contracts always at the end); filter by status and reminders
- **Event History** — Unified history of subscription events (changes, reminders, notifications) with a dedicated history screen
- **Localization** — English, Czech, German, Hungarian, Italian, and Polish UI; language preference persisted and applied at startup
- **Theme** — Light / dark / system theme switching, persisted
- **Backup & Restore** — JSON export/import with SHA-256 checksum, replace or merge modes
- **Privacy First** — All data stored locally in Room (SQLite); no network calls, no analytics

## Tech Stack

| Category | Technology |
|----------|-----------|
| **Language** | Kotlin (JVM target 21) |
| **UI Framework** | Jetpack Compose (Material 3) |
| **Database** | Room (SQLite) |
| **Architecture** | MVVM with ViewModel + Flow-based state |
| **Background Tasks** | WorkManager + AlarmManager |
| **Notifications** | Android NotificationManager with action buttons |
| **Serialization** | Gson |
| **Build System** | Gradle Kotlin DSL (KTS) |
| **Code Generation** | KSP (Kotlin Symbol Processing) for Room |

## Building & Running

### Prerequisites

- **Android Studio** (latest stable recommended)
- **JDK 21** (configured in `app/build.gradle.kts`)
- **Android SDK**: minSdk 24, targetSdk 37, compileSdk 37 (`compileSdkMinor = 2`)

### Build Commands

```bash
# Debug build
./gradlew assembleDebug

# Release build (minified + signed)
./gradlew assembleRelease

# Run on connected device/emulator
./gradlew installDebug
```

### Configuration

- **Application ID**: `com.substrack`
- **Minimum Android Version**: API 24 (Android 7.0 Nougat)
- **Target Android Version**: API 37
- **Compile SDK**: API 37

## Project Structure

```
SubsTrack/
├── app/
│   ├── src/main/java/com/substrack/
│   │   ├── data/                    # Data layer (entity, DAO, database, enums, backup)
│   │   ├── ui/                      # Compose UI
│   │   │   ├── contract/            # Contract period selector
│   │   │   ├── form/                # Subscription form, service picker
│   │   │   ├── list/                # Subscription list
│   │   │   ├── reminder/            # Reminder settings dialog
│   │   │   ├── settings/            # Settings, backup, event history screens
│   │   │   ├── sort/                # Sort/filter bottom sheet
│   │   │   └── theme/               # App theme
│   │   ├── viewmodel/               # SubscriptionViewModel with Flow-based state
│   │   ├── workers/                 # ProlongationCheckWorker (WorkManager)
│   │   ├── scheduler/               # ReminderScheduler (AlarmManager)
│   │   ├── receiver/                # Notification actions, reminder alarms, boot receiver
│   │   ├── util/                    # NotificationHelper, DateUtils
│   │   ├── DashboardSection.kt      # Scrollable year/month/week dashboard
│   │   ├── DashboardPages.kt        # Dashboard page composition
│   │   ├── DashboardWidgets.kt      # Reusable dashboard widgets
│   │   ├── ProlongPeriodDialog.kt   # Prolongate-until period picker
│   │   ├── SubscriptionActionsSheet.kt # Per-subscription actions
│   │   ├── MainActivity.kt          # Main UI entry point
│   │   └── SubsTrackApp.kt          # Application class
│   ├── src/main/res/                # Resources (values/, values-cs/, values-de/, values-pl/, drawables, themes)
│   └── build.gradle.kts             # App-level Gradle configuration
├── docs/                            # Documentation (ARCHITECTURE, API, DEVELOPMENT, store-listings)
└── gradle/                          # Gradle wrapper
```

## Testing

Tests are located in `app/src/test/java/com/substrack/`:

- Unit tests for the ViewModel
- DAO tests with in-memory Room database, including real-SQLite migration execution tests
- UI component tests
- Tests for language selection, sorting, backup/restore, exchange rates, periodic reminders, and data-layer logic

```bash
# All JVM tests (no device needed)
./gradlew test

# Specific test class
./gradlew test --tests "com.substrack.viewmodel.SubscriptionViewModelTest"
```

## Documentation

| Document | Description |
|----------|-------------|
| [Architecture](docs/ARCHITECTURE.md) | Detailed architecture, data flow, component interactions |
| [API & Data Model](docs/API.md) | Data model, ViewModel API, database schema |
| [Development Guide](docs/DEVELOPMENT.md) | Development setup, build instructions, testing guide |
| [Store Listings](docs/store-listings.md) | Store listing metadata (Google Play / F-Droid) |
| [F-Droid repository](docs/fdroid/CUSTOM-REPO.md) | Custom F-Droid repo: hosting, build/deploy scripts, key backup |
| [Privacy Policy](docs/PRIVACY.md) | What data the app collects (spoiler: none) |
| [Contributing](CONTRIBUTING.md) | How to contribute to the project |

## Contributing

Contributions are welcome! Please follow these steps:

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Commit your changes (`git commit -m 'Add amazing feature'`)
4. Push to the branch (`git push origin feature/amazing-feature`)
5. Open a Pull Request

Please ensure:
- Code follows the existing MVVM architecture
- UI changes use Jetpack Compose + Material 3
- Tests are included for new data-layer logic
- `./gradlew test` passes before submitting

## Privacy

SubsTrack stores all data locally on your device using Room (SQLite). The app:
- Makes **no network calls**
- Collects **no analytics or telemetry**
- Requires **no account or sign-in**
- Stores **no data in the cloud**

Notes on backups:

- **Android system cloud backup is disabled** by explicit backup rules, so the
  app's data is never uploaded to Google Drive or any other cloud service.
  Device-to-device transfer (local phone migration) remains available.
- The in-app **JSON export is not encrypted** — it is readable plain JSON with a
  SHA-256 checksum used only for integrity verification on import. See
  [Privacy Policy](docs/PRIVACY.md) for the full details.

## About

SubsTrack is designed, developed, and maintained by **Tomáš Kupec** ([@kuptom](https://github.com/kuptom)).

The app is free and open source (MIT). If you find it useful and would like to support its continued development, consider a donation — there are no ads, tracking, or in-app purchases, so contributions from users are what keeps the project going.

## Donate

Donations are welcome via cryptocurrency (same addresses as in the app's donation sheet):

| Currency | Address |
|----------|---------|
| **Bitcoin (BTC)** | `bc1q32nshq5h9emly5xsxzaep2hdekpd3jhaanmqej` |
| **Lightning** | `substrack@cake.cash` |
| **Litecoin (LTC)** | `ltc1q050h07p43t5rhsj8c8cj58tkh6687unxauyta2` |
| **Litecoin MWEB** | `ltcmweb1qqwekxeplfse64l36zfsx7l2vzr3j9ukm733e50t0dlw3awuw5lff7qhes730485u7fx9z8pz0aleus05x8at49rylal9t5ug7yh08d6yyu2afvql` |
| **Monero (XMR)** | `48Y7dMJsLrWdqZadZofoWhg3d8wUVkRxdDv8F3FpnvxRadtyPapRsUpf4KSuDQJcEaZX2MvhV1nSFApzu4EjJGEpMjaG5MY` |

QR codes for BTC, LTC, and XMR are available in the app under **Settings → Donate**.

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.

## Acknowledgments

- [Jetpack Compose](https://developer.android.com/jetpack/compose) — Modern Android UI toolkit
- [Room](https://developer.android.com/training/data-storage/room) — SQLite abstraction layer
- [Material 3](https://m3.material.io/) — Material Design system
- [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) — Background task scheduling

### AI-assisted development

SubsTrack was built with the help of local AI tooling — fully offline, running on the developer's own hardware:

- [AiderDesk](https://github.com/magiksoft/aider-desk) — open-source AI orchestration platform used to steer, review, and coordinate the development
- [Qwen4-35B-A3B](https://huggingface.co/Qwen/Qwen4-35B-A3B) — the local LLM that assisted with coding, review, and documentation
- [shifter-780m](https://github.com/busterwood/shifter-780m) — fast local LLM inference engine (AMD Radeon 780M APU) used to run the model