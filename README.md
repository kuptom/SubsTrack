# SubsTrack

**SubsTrack** is an Android app for tracking subscriptions, managing costs, and receiving timely notifications before contract renewals or expirations. All data stays on your device — no cloud, no account, no tracking.

![Kotlin](https://img.shields.io/badge/Kotlin-21-7F52FF?logo=kotlin&logoColor=white)
![Android](https://img.shields.io/badge/Android-5.0%2B-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue.svg)
![Platform](https://img.shields.io/badge/Platform-Android%20API%2021%20to%2036-brightgreen)

## Screenshots

<div align="center">

| Dashboard | Subscription list | Service picker |
| :---: | :---: | :---: |
| <img src="docs/screenshots/en_dashboard.png" width="300" alt="Dashboard with yearly totals and top services" /> | <img src="docs/screenshots/en_list.png" width="300" alt="All-time subscription list with lifetime costs" /> | <img src="docs/screenshots/en_services.png" width="300" alt="Predefined service and icon picker" /> |
| *Yearly totals & top services* | *Lifetime costs per subscription* | *24 predefined services* |

| Add subscription | Subscription actions | Appearance & language |
| :---: | :---: | :---: |
| <img src="docs/screenshots/en_add.png" width="300" alt="Add subscription form with frequency and price" /> | <img src="docs/screenshots/en_actions.png" width="300" alt="Subscription actions: edit, remind, suspend, cancel" /> | <img src="docs/screenshots/en_settings.png" width="300" alt="Theme, language and currency settings" /> |
| *Quick-add form with price & frequency* | *Edit, remind, suspend or cancel* | *Theme, language, dashboard currency* |

</div>

## Features

- **Subscription Management** — Add, edit, suspend, or terminate subscriptions with name, cost, payment frequency, and currency
- **Dashboard** — Horizontally-scrolling yearly/monthly/weekly summaries grouped by currency, with accrued and predicted cost per period
- **Multi-Currency Support** — Track in CZK, EUR, USD, GBP, PLN, CHF with per-currency totals and configurable exchange rates
- **Smart Notifications** — Multi-phase reminders (30 days → critical → final) with prolong/snooze actions from the notification panel
- **Reminder Presets** — Per-subscription reminder configuration (1 week, 2 weeks, 30 days, 60 days, or custom); indefinite contracts can also get periodic reminders on a monthly interval
- **Prolongate-Until Flow** — Extend a contract by a chosen period directly from a subscription or its notification
- **24 Predefined Services** — Quick-add popular services (Netflix, Spotify, YouTube, etc.) with built-in icons; custom emoji icons supported
- **Contract Duration Types** — Fixed-duration contracts (days, months, years, specific date) and indefinite subscriptions
- **Sorting & Filtering** — Sort by name, price, frequency, or expiry date (indefinite contracts always at the end); filter by status and reminders
- **Event History** — Unified history of subscription events (changes, reminders, notifications) with a dedicated history screen
- **Localization** — English, Czech, German, and Polish UI; language preference persisted and applied at startup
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
- **Android SDK**: minSdk 21, targetSdk 36, compileSdk 36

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
- **Minimum Android Version**: API 21 (Android 5.0 Lollipop)
- **Target Android Version**: API 36
- **Compile SDK**: API 36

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

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.

## Acknowledgments

- [Jetpack Compose](https://developer.android.com/jetpack/compose) — Modern Android UI toolkit
- [Room](https://developer.android.com/training/data-storage/room) — SQLite abstraction layer
- [Material 3](https://m3.material.io/) — Material Design system
- [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) — Background task scheduling