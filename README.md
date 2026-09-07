# SubsTrack

**SubsTrack** is an Android application for tracking subscription services, managing costs, and receiving timely notifications before contract renewals or expirations.

## Features

- **Subscription Management**: Add, edit, and delete subscription entries with details like name, cost, payment frequency, and currency.
- **Cost Tracking**: View annual costs grouped by currency, with clear breakdowns for each subscription.
- **Contract Duration Types**: Support for fixed-duration contracts (days, months, years, specific date) and indefinite subscriptions.
- **Smart Notifications**: Automatic background checks every 12 hours that send notifications when a contract is approaching its end date.
- **Notification Actions**: Directly prolong or snooze notifications from the notification panel.
- **Predefined Services**: Quick-add popular services (Netflix, Spotify, YouTube, etc.) with built-in icons.
- **Custom Icons**: Use emoji for services not in the predefined list.
- **Multi-Currency Support**: Track subscriptions in different currencies (CZK, EUR, USD, GBP, etc.) with symbol display.
- **Dismissal Control**: Temporarily dismiss notifications until tomorrow noon or permanently clear dismissal.

## Tech Stack

| Category | Technology |
|----------|-----------|
| **Language** | Kotlin 17 |
| **UI Framework** | Jetpack Compose (Material 3) |
| **Database** | Room (SQLite) |
| **Architecture** | MVVM with ViewModel + Repository pattern |
| **Background Tasks** | WorkManager (periodic 12h checks) |
| **Notifications** | Android NotificationManager with action buttons |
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
│   │   │   └── PredefinedService.kt # Sealed class for service presets
│   │   ├── viewmodel/
│   │   │   └── SubscriptionViewModel.kt  # ViewModel with Flow-based state
│   │   ├── workers/
│   │   │   └── ProlongationCheckWorker.kt # Background prolongation checker
│   │   ├── util/
│   │   │   └── NotificationHelper.kt     # Notification creation & sending
│   │   ├── receiver/
│   │   │   └── NotificationActionReceiver.kt # Broadcast for notification actions
│   │   ├── MainActivity.kt  # Main UI entry point (contains all composables)
│   │   └── SubsTrackApp.kt  # Application class (database + ViewModel initialization)
│   ├── src/main/res/          # Resources (drawables, strings, themes)
│   └── build.gradle.kts       # App-level Gradle configuration
├── docs/                      # Documentation folder
└── gradle/                    # Gradle wrapper
```

## Building & Running

### Prerequisites

- **Android Studio** (latest stable version recommended)
- **JDK 17** (configured in `gradle.properties`)
- **Android SDK**: minSdk 21, targetSdk 34, compileSdk 35

### Build Commands

```bash
# Debug build
./gradlew assembleDebug

# Release build (with minification)
./gradlew assembleRelease

# Run on connected device/emulator
./gradlew installDebug
```

### Configuration

- **Application ID**: `com.substrack`
- **Minimum Android Version**: API 21 (Android 5.0 Lollipop)
- **Target Android Version**: API 34 (Android 14)
- **Compile SDK**: API 35

## Database

The app uses Room with a single table (`subscriptions`) at version 7. Six migrations exist for schema evolution. See [API.md](API.md#database-schema) for full schema details.

## Testing

Tests are located in `app/src/test/java/com/substrack/`. The project includes:

- Unit tests for ViewModel
- DAO tests with in-memory Room database
- UI component tests (SubsTrackScreenTest)

Run tests with:
```bash
./gradlew test
```

## License

This project is for personal/internal use.
