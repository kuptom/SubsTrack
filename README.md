# SubsTrack

**SubsTrack** is an Android application for tracking subscription services, managing costs, and receiving timely notifications before contract renewals or expirations.

## Features

- **Subscription Management**: Add, edit, and delete subscription entries with details like name, cost, payment frequency, and currency.
- **Dashboard**: Horizontally-scrolling view with year/month/week summaries, grouped by currency.
- **Cost Tracking**: View annual/period costs grouped by currency, with clear breakdowns for each subscription.
- **Contract Duration Types**: Support for fixed-duration contracts (days, months, years, specific date) and indefinite subscriptions.
- **Smart Notifications**: Automatic background checks that send notifications when a contract is approaching its end date, with prolong/snooze actions from the notification panel.
- **Reminder Settings**: Per-subscription reminder configuration (frequency, lead time) with per-currency yearly totals.
- **Predefined Services**: Quick-add popular services (Netflix, Spotify, YouTube, etc.) with built-in icons; custom icons via emoji.
- **Sorting**: Sort the subscription list by name, price, frequency, or expiry date (indefinite contracts always stay at the end).
- **Localization**: English and Czech UI strings (`values/` and `values-cs/`); language preference persisted and applied at startup.
- **Multi-Currency Support**: Track subscriptions in different currencies (CZK, EUR, USD, GBP, etc.) with symbol display.
- **Theme**: Light / dark / system theme switching, persisted.
- **Dismissal Control**: Temporarily dismiss notifications or permanently clear dismissals.

## Tech Stack

| Category | Technology |
|----------|-----------|
| **Language** | Kotlin (JVM target 21) |
| **UI Framework** | Jetpack Compose (Material 3) |
| **Database** | Room (SQLite) |
| **Architecture** | MVVM with ViewModel + Flow-based state |
| **Background Tasks** | WorkManager + AlarmManager (periodic checks and reminder alarms) |
| **Notifications** | Android NotificationManager with action buttons |
| **Serialization** | Gson |
| **Build System** | Gradle Kotlin DSL (KTS) |
| **Code Generation** | KSP (Kotlin Symbol Processing) for Room |

## Project Structure

```
SubsTrack/
├── app/
│   ├── src/main/java/com/substrack/
│   │   ├── data/                    # Data layer
│   │   │   ├── Subscription.kt      # Entity + extension functions
│   │   │   ├── SubscriptionDao.kt   # Room DAO interface
│   │   │   ├── SubscriptionDatabase.kt # Database singleton + migrations
│   │   │   ├── AppLanguage.kt       # Supported languages (en/cs)
│   │   │   ├── LanguagePreference.kt # Language preference persistence
│   │   │   ├── SortOption.kt        # Sorting model + comparator
│   │   │   ├── Currency.kt / Money.kt / CurrencyPreference.kt
│   │   │   ├── ReminderConfig.kt    # Notification reminder config
│   │   │   ├── NotificationHistory.kt, ThemePreference.kt
│   │   │   └── PredefinedService.kt # Sealed class for service presets
│   │   ├── ui/                      # MoneyInput field, reminder/settings screens
│   │   ├── viewmodel/
│   │   │   └── SubscriptionViewModel.kt  # ViewModel with Flow-based state
│   │   ├── workers/
│   │   │   └── ProlongationCheckWorker.kt # Background prolongation checker
│   │   ├── scheduler/ReminderScheduler.kt, receiver/  # Alarm + notification actions
│   │   ├── util/NotificationHelper.kt     # Notification creation & sending
│   │   ├── DashboardSection.kt      # Scrollable year/month/week dashboard
│   │   ├── MainActivity.kt          # Main UI entry point
│   │   └── SubsTrackApp.kt          # Application class
│   ├── src/main/res/                # Resources (values/, values-cs/, drawables, themes)
│   └── build.gradle.kts             # App-level Gradle configuration
├── docs/                            # Documentation (ARCHITECTURE, API, DEVELOPMENT)
└── gradle/                          # Gradle wrapper
```

## Building & Running

### Prerequisites

- **Android Studio** (latest stable version recommended)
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
- **versionCode / versionName**: 1 / 1.0

### Release signing

Release builds read signing credentials from (in order of precedence):

1. CI environment variables (`SUBSTrack_STORE_FILE`, `SUBSTrack_STORE_PASSWORD`, `SUBSTrack_KEY_ALIAS`, `SUBSTrack_KEY_PASSWORD`)
2. `local.properties` (gitignored)
3. `gradle.properties`

The default keystore path is `../new_release.jks`. Do not commit real credentials — `local.properties` is excluded via `.gitignore`.

## Database

The app uses Room with a single table (`subscriptions`) at version 7. Six migrations exist for schema evolution. See [docs/API.md](docs/API.md#database-schema) for full schema details.

## Testing

Tests are located in `app/src/test/java/com/substrack/`:

- Unit tests for the ViewModel
- DAO tests with in-memory Room database
- UI component tests (SubsTrackScreenTest)
- Tests for language selection, sorting, and other data-layer logic

Run tests with:
```bash
./gradlew test
```

## License

This project is for personal/internal use.
