<div align="center">

# SubsTrack

**by Tomáš Kupec**

### Your subscriptions. Your contracts. Your control.

Private, offline-first Android app for managing subscriptions, recurring
costs and contract renewals. Everything stays on your device —
**no cloud, no account, no tracking, no ads.**

[![Version](https://img.shields.io/badge/version-1.1.0-4CAF50?logo=git&logoColor=white)](https://github.com/kuptom/SubsTrack/releases)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%2B)-3DDC84?logo=android&logoColor=white)](docs/ARCHITECTURE.md)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?logo=kotlin&logoColor=white)](docs/REPRODUCIBLE_BUILD.md)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![F-Droid](https://img.shields.io/badge/F--Droid-custom%20repo-1EBD6A?logo=fdroid&logoColor=white)](https://github.com/kuptom/substrack-fdroid)
[![Privacy](https://img.shields.io/badge/Privacy-no%20tracking%20%7C%20no%20telemetry-ff69b4)](docs/PRIVACY.md)

</div>

---

## Screenshots

<div align="center">

<img src="docs/screenshots/demo.gif" width="290" alt="SubsTrack app tour (dark theme): dashboard with yearly totals, subscription list, service picker, add-subscription form, subscription actions, and appearance & language settings" />
&nbsp;&nbsp;&nbsp;
<img src="docs/screenshots/demo-light.gif" width="290" alt="SubsTrack app tour (light theme): dashboard with yearly totals, subscription list, service picker, add-subscription form, subscription actions, and appearance & language settings" />

*Dark & light theme · Dashboard with yearly totals · Subscription list · Service picker · Quick-add form · Subscription actions · Appearance & language settings*

</div>

---

## Features

### 📊 Dashboard & cost tracking
- **Subscription management** — add, edit, suspend or terminate subscriptions with name, cost, payment frequency and currency
- **Yearly / monthly / weekly dashboard** — horizontally-scrolling summaries grouped by currency, with accrued vs. projected cost per period
- **Multi-currency** — CZK, EUR, USD, GBP, PLN, CHF, HUF with per-currency totals and user-configurable indicative exchange rates
- **Sorting & filtering** — by name, price, frequency or expiry date (indefinite contracts always last); filter by status and reminders
- **24 predefined services** — quick-add for popular services (Netflix, Spotify, YouTube, …) with built-in icons; custom emoji icons supported
- **Flexible contract durations** — fixed (days, months, years, specific date) or indefinite

### 🔔 Notifications & reminders
- **Smart reminders** — one configurable reminder per subscription (N days before expiry, at a chosen hour) with **snooze, prolong and cancel** actions right from the notification panel
- **Periodic reminders** — indefinite contracts can get recurring reminders every N days/weeks/months/years, anchored on the start-date anniversary
- **Reliable delivery** — 12-hour WorkManager fallback re-checks alarms lost to reboot or Doze
- **Prolongate-until flow** — extend a contract by a chosen period directly from a subscription or its notification
- **Event history** — unified log of subscription events (changes, reminders, notifications) with a dedicated history screen and a clear-history action

### 🌍 Language & appearance
- **6 languages** — English, Czech, German, Hungarian, Italian and Polish; preference persisted and applied at startup
- **Light / dark / system theme**, persisted

### 🔒 Privacy & backup
- **Fully offline** — all data stored locally in Room (SQLite); no network calls, no analytics, no account
- **Cloud backup disabled** — explicit backup rules keep app data out of Google Drive; device-to-device transfer still works
- **JSON export/import** — optional AES-256-GCM encrypted export (PBKDF2, 210 000 iterations), SHA-256 checksum, replace or merge modes

---

## Tech stack

| Category | Technology |
|----------|------------|
| **Language** | Kotlin 2.3 (JVM target 21) |
| **UI** | Jetpack Compose (Material 3, Compose BOM-managed) |
| **Database** | Room 2.8 (SQLite, schema-exported migrations, v21) |
| **Architecture** | MVVM — ViewModel + Flow/StateFlow, DAO as single source of truth |
| **Background work** | WorkManager 2.12 + AlarmManager |
| **Serialization** | Gson |
| **Build** | Gradle (KTS) · AGP 9.5 · KSP · core library desugaring (java.time etc. on API 24–25) |
| **Release** | Minified (R8) · V1+V2+V3 signing · [reproducible builds](docs/REPRODUCIBLE_BUILD.md) |
| **Testing** | JUnit 4 · Turbine · kotlinx-coroutines-test · real-SQLite migration tests (685+ JVM tests) |

---

## Install

SubsTrack is distributed via the developer's **custom F-Droid repository**.
The app is **not (yet) listed** on the official [F-Droid repository](https://f-droid.org/).

**QR code** — scan it in **F-Droid → Settings → Repositories → Add repository → Scan QR**:

<img src="docs/fdroid/qr-fdroid.png" width="200" alt="QR code for adding the SubsTrack F-Droid repository" />

**Or manually:**

1. Open **F-Droid** → **Settings** → **Repositories** → **Add repository**
2. Enter the URL:

   ```
   https://kuptom.github.io/substrack-fdroid/fdroid/repo/
   ```

3. Confirm the repository signing key fingerprint:

   ```
   49:DD:55:E5:95:FB:BB:B8:EF:6C:82:60:FC:B3:23:CD:09:69:8C:48:60:CC:64:9A:9A:C1:0A:54:37:8D:9E:15
   ```

Once added, **updates are delivered automatically** through F-Droid like any other app.

Repository: [github.com/kuptom/substrack-fdroid](https://github.com/kuptom/substrack-fdroid) ·
Release APKs & checksums: [GitHub Releases](https://github.com/kuptom/SubsTrack/releases)

---

## Building & running

### Prerequisites

- **Android Studio** (latest stable recommended)
- **JDK 21** (configured in `app/build.gradle.kts`)
- **Android SDK** — minSdk 24 (Android 7.0), targetSdk 37, compileSdk 37 (`compileSdkMinor = 2`)

### Build commands

```bash
./gradlew assembleDebug    # debug build
./gradlew assembleRelease  # release build (minified, signed if keystore present)
./gradlew installDebug     # install on connected device/emulator
./gradlew test             # all JVM unit tests (no device needed)
```

### Tests

Tests live in `app/src/test/java/com/substrack/`:

- ViewModel tests, DAO tests with in-memory Room, UI component tests
- Real-SQLite migration execution tests (no Robolectric needed)
- Coverage: language selection, sorting, backup/restore, exchange rates, periodic reminders, DST/timezone handling, dashboard aggregation

```bash
./gradlew test                                          # everything
./gradlew test --tests "com.substrack.viewmodel.SubscriptionViewModelTest"  # single class
```

---

## Project structure

```
SubsTrack/
├── app/
│   ├── src/main/java/com/substrack/
│   │   ├── data/                     # Room entities, DAOs, preferences, backup, enums
│   │   ├── ui/                       # Compose UI
│   │   │   ├── contract/             # Contract period selector
│   │   │   ├── form/                 # Subscription form, service picker
│   │   │   ├── list/                 # Subscription list
│   │   │   ├── reminder/             # Reminder settings
│   │   │   ├── settings/             # Settings, backup, donation, event history
│   │   │   ├── sort/                 # Sort/filter bottom sheet
│   │   │   └── theme/                # App theme
│   │   ├── viewmodel/                # SubscriptionViewModel (Flow-based state)
│   │   ├── workers/                  # ProlongationCheckWorker (WorkManager fallback)
│   │   ├── scheduler/                # ReminderScheduler (AlarmManager)
│   │   ├── receiver/                 # Notification actions, alarm & boot receivers
│   │   ├── util/                     # NotificationHelper, DateUtils, RateConversion
│   │   ├── DashboardSection.kt       # Scrollable year/month/week dashboard
│   │   ├── ProlongPeriodDialog.kt    # Prolongate-until period picker
│   │   ├── SubscriptionActionsSheet.kt
│   │   └── MainActivity.kt           # Main UI entry point
│   ├── src/main/res/                 # values/, values-cs/-de/-hu/-it/-pl/, drawables
│   ├── src/test/                     # JVM unit tests
│   └── build.gradle.kts
├── docs/                             # Architecture, API, development, releases, F-Droid
└── gradle/                           # Gradle wrapper
```

---

## Documentation

| Document | Description |
|----------|-------------|
| [Changelog](CHANGELOG.md) | Notable changes per release (Keep a Changelog) |
| [Architecture](docs/ARCHITECTURE.md) | Data flow, component interactions, Room schema v21 |
| [API & data model](docs/API.md) | Data model, ViewModel API, database schema |
| [Development guide](docs/DEVELOPMENT.md) | Setup, build instructions, manual test checklist |
| [Reproducible builds](docs/REPRODUCIBLE_BUILD.md) | Exact toolchain versions, build & APK verification |
| [F-Droid custom repo](docs/fdroid/CUSTOM-REPO.md) | Hosting, build/deploy scripts, key backup |
| [Privacy policy](docs/PRIVACY.md) | What data the app collects (spoiler: none) |
| [Store listings](docs/store-listings.md) | Google Play / F-Droid listing metadata |
| [Contributing](CONTRIBUTING.md) | How to contribute |

---

## Privacy

SubsTrack stores all data locally on your device using Room (SQLite). The app:

- makes **no network calls**
- collects **no analytics or telemetry**
- requires **no account or sign-in**
- stores **no data in the cloud**

Notes on backups:

- **Android cloud backup is disabled** by explicit backup rules, so app data is
  never uploaded to Google Drive or any other cloud service. Device-to-device
  transfer (local phone migration) remains available.
- The in-app **JSON export can be optionally encrypted** with a password
  (AES-256-GCM, PBKDF2-HMAC-SHA256 with 210 000 iterations). Without a
  password the export is plain JSON with a SHA-256 checksum used only for
  integrity verification on import.
  Full details in the [Privacy Policy](docs/PRIVACY.md).

---

## Contributing

Contributions are welcome:

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Commit your changes (`git commit -m 'Add amazing feature'`)
4. Push to the branch (`git push origin feature/amazing-feature`)
5. Open a Pull Request

Please ensure:

- code follows the existing MVVM architecture
- UI changes use Jetpack Compose + Material 3
- tests are included for new data-layer logic
- `./gradlew test` passes before submitting

---

## About & donate

SubsTrack is designed, developed and maintained by
**[Tomáš Kupec](https://github.com/kuptom)**.

The app is free and open source (MIT). There are no ads, tracking or in-app
purchases — contributions from users are what keeps the project going.
Donations are welcome via cryptocurrency (same addresses as in the app under
**Settings → Donate**, QR codes included):

| Currency | Address |
|----------|---------|
| **Bitcoin (BTC)** | `bc1q32nshq5h9emly5xsxzaep2hdekpd3jhaanmqej` |
| **Lightning** | `substrack@cake.cash` |
| **Litecoin (LTC)** | `ltc1q050h07p43t5rhsj8c8cj58tkh6687unxauyta2` |
| **Litecoin MWEB** | `ltcmweb1qqwekxeplfse64l36zfsx7l2vzr3j9ukm733e50t0dlw3awuw5lff7qhes730485u7fx9z8pz0aleus05x8at49rylal9t5ug7yh08d6yyu2afvql` |
| **Monero (XMR)** | `48Y7dMJsLrWdqZadZofoWhg3d8wUVkRxdDv8F3FpnvxRadtyPapRsUpf4KSuDQJcEaZX2MvhV1nSFApzu4EjJGEpMjaG5MY` |

---

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.

---

## Acknowledgments

- [Jetpack Compose](https://developer.android.com/jetpack/compose) — modern Android UI toolkit
- [Room](https://developer.android.com/training/data-storage/room) — SQLite abstraction layer
- [Material 3](https://m3.material.io/) — Material Design system
- [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) — background task scheduling

### AI-assisted development

SubsTrack was built with the help of local AI tooling — fully offline, running
on the developer's own hardware:

- [AiderDesk](https://github.com/magiksoft/aider-desk) — open-source AI orchestration platform used to steer, review and coordinate development
- [Qwen4-35B-A3B](https://huggingface.co/Qwen/Qwen4-35B-A3B) — local LLM assisting with coding, review and documentation
- [shifter-780m](https://github.com/busterwood/shifter-780m) — fast local LLM inference engine (AMD Radeon 780M APU) used to run the model