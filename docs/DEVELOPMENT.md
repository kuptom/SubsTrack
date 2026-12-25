# SubsTrack - Development Guide

## Setup

### Prerequisites

1. **Android Studio** — Latest stable version recommended (Electric Eel or newer)
2. **JDK 21** — `sourceCompatibility`/`targetCompatibility` = Java 21, `jvmTarget = "21"`.
   The project does **not** pin a JDK in `gradle.properties` (machine-specific). Set it per machine in `~/.gradle/gradle.properties` (e.g. `org.gradle.java.home=/path/to/jdk-21`) or export `JAVA_HOME`.
3. **Android SDK**:
   - Minimum: API 24 (Android 7.0 Nougat)
   - Target: API 37
   - Compile: API 37.2 (`compileSdk = 37`, `compileSdkMinor = 2`; platform `android-37.2` installed via sdkmanager)

### Build Speed

`gradle.properties` enables: Gradle daemon, parallel builds, build cache, incremental Kotlin compilation, 4 GB JVM heap. Local build works with any machine that has JDK 21 configured via `~/.gradle/gradle.properties` or `JAVA_HOME`. CI uses `actions/setup-java` with Temurin 21 (see `.github/workflows/ci.yml`).

### Initial Setup

```bash
# Clone the repository
git clone <repository-url>
cd "LLM - testy/SubsTrack"

# Sync Gradle dependencies (also done automatically by Android Studio)
./gradlew --refresh-dependencies
```

## Project Structure

```
SubsTrack/
├── app/
│   ├── src/main/java/com/substrack/
│   │   ├── data/                    # Data layer: entities, DAO, database
│   │   ├── viewmodel/               # ViewModel for UI state management
│   │   ├── workers/                 # WorkManager background tasks
│   │   ├── util/                    # Utilities (NotificationHelper)
│   │   ├── receiver/                # Broadcast receivers
│   │   ├── MainActivity.kt          # All UI composables + activity
│   │   └── SubsTrackApp.kt          # Application class
│   ├── src/main/res/                # Resources: strings, drawables, themes
│   ├── src/test/java/com/substrack/ # Unit & integration tests
│   └── build.gradle.kts             # App-level build config
├── docs/                            # Project documentation
├── gradle/                          # Gradle wrapper
├── build.gradle.kts                 # Project-level build config
├── settings.gradle.kts              # Project settings
└── gradle.properties                # Gradle properties
```

## Building

### Debug Build

```bash
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk
```

### Release Build

```bash
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release-unsigned.apk
# Note: Requires signing configuration in build.gradle.kts
```

### Run on Device/Emulator

```bash
./gradlew installDebug
```

## Running Tests

```bash
# All JVM tests (no device needed)
./gradlew test

# Specific test class
./gradlew test --tests "com.substrack.viewmodel.SubscriptionViewModelTest"

# Connected device tests (NOT part of CI — see the manual checklist below)
./gradlew connectedAndroidTest
```

> Device/emulator-only behaviour (reboot, Doze, disabled notifications, exact-alarm
> permission, battery optimization, DST/timezone changes) is verified manually via
> the **Manual device/emulator test checklist** section below — instrumented tests
> are intentionally kept out of CI to keep it reliable.

> Note: `local.properties` (Android SDK path + signing config) is required for local builds but must never be committed — keep it out of git. CI injects the SDK automatically; do not commit `local.properties`, `*.jks`, or signing passwords.

## CI

GitHub Actions (`.github/workflows/ci.yml`) runs on push to `main`/`master` and on PRs:
1. `assembleDebug`
2. `assembleRelease` (unsigned — verifies the release variant builds without a keystore; complements `fdroid-build.yml`, which checks the tagged release path)
3. `./gradlew test` (all JVM unit tests, debug + release variants)
4. `./gradlew lintDebug` — **blocking**

### CI lint policy

Lint **fails the build**. Since the InvalidVectorPath (`-.013` → `-0.013` in
`pathData`) and MissingTranslation cleanup, `lintDebug` passes with zero
errors; previously-baselined issues live in `app/lint-baseline.xml`.
Known-benign issues may be added to the baseline via
`./gradlew updateLintBaseline` — anything that is a real defect (crash risk,
missing translation, API misuse) must be fixed, not baselined.

Instrumented (emulator) tests are deliberately **not** part of CI: emulator
jobs are slow and flaky on shared runners and would make CI unreliable.
Device-specific behaviour is covered by the manual checklist below instead.

## Manual device/emulator test checklist

Run these scenarios on a real device or emulator before releasing. They cover
behaviour that JVM unit tests cannot reach (AlarmManager, Doze, notification
channels, reboot). Suggested emulator: any API 24+ system image (the app's
minSdk is 24; test at least one API < 31 device for the `setExact` path and
one API ≥ 31 device for the exact-alarm-permission path).

### 1. Reminder alarm survives device reboot
1. Create a subscription with an expiry a few days out, reminders enabled, lead time such that the trigger is tomorrow.
2. Wait for (or force) the reminder to be armed; reboot the device.
3. **Expected:** after boot, the reminder receiver re-arms alarms (BOOT_COMPLETED handling); the notification still fires at the configured hour. Verify with `adb shell dumpsys alarm | grep substrack`.

### 2. Doze / App Standby
1. Arm a reminder; leave the device idle, screen off, unplugged for 30+ minutes (or force Doze: `adb shell cmd deviceidle force-idle`).
2. **Expected:** `setExactAndAllowWhileIdle` still delivers the alarm during Doze (timing may drift, delivery must not be lost). Check `adb shell dumpsys deviceidle`.

### 3. Notifications disabled
1. Disable the app's notification channel (Settings → Apps → SubsTrack → Notifications), or deny the POST_NOTIFICATIONS permission (API 33+).
2. Trigger a reminder.
3. **Expected:** no crash; the app/worker degrades gracefully (alarm path does not depend on notification delivery); re-enabling notifications does not break subsequent reminders.

### 4. Exact-alarm permission revoked (API 31+)
1. Revoke "Alarms & reminders" for the app (Settings → Apps → SubsTrack → Alarms & reminders).
2. Trigger a reminder.
3. **Expected:** `scheduleReminder` falls back to `setAndAllowWhileIdle` (no SecurityException crash); reminder still fires, possibly with window delay.

### 5. Battery optimization / background restrictions
1. Enable battery optimization for the app (or set "Restricted" bucket on API 31+).
2. Let a reminder period elapse.
3. **Expected:** WorkManager periodic check still runs (possibly delayed); no ANR/crash; reminders eventually delivered.

### 6. Timezone / DST change (device travel)
1. Set the device timezone to a zone with a DST transition soon (e.g. Europe/Prague around the last Sunday of March/October, or Australia/Sydney around the first Sunday of April/October).
2. Arm a reminder whose trigger day IS the transition day; also set the reminder hour to 23.
3. **Expected:** the reminder fires at exactly the configured local hour on the correct calendar day (no ±1 h shift, no day skip). JVM coverage: `DateUtilsDstTimezoneTest`, `DashboardAggregationDstTest`, `ReminderSchedulerDstTest`.

### 7. Alarm after force-stop
1. Force-stop the app, then let a reminder period elapse.
2. **Expected:** documented limitation — alarms scheduled via AlarmManager survive force-stop on most OEM ROMs, but some OEMs (Xiaomi/Huawei) kill them; if the reminder does not fire, re-open the app once to re-arm. Note this in release notes rather than "fixing" it in code.

Record results (pass/fail + device/API level) in the release checklist when tagging a release.

## AiderDesk (AI assistant setup)

Project-level agents live in `.aider-desk/agents/` (orchestrator, dev, reviewer, tester) and share rules from `.aider-desk/rules/`. CodeGraph is configured for the dev/reviewer/tester agents as the preferred way to locate code — agents should call `codegraph-explore`/`codegraph-search` before grep.

Project commands in `.aider-desk/commands/`: `/build` (assembleDebug), `/review` (git status + diff). The built-in `/test` command runs `./gradlew test`.

### Test Locations

| File | Purpose |
|------|---------|
| `app/src/test/java/com/substrack/viewmodel/SubscriptionViewModelTest.kt` | ViewModel CRUD + Flow state tests |
| `app/src/test/java/com/substrack/data/SubscriptionDaoTest.kt` | DAO operations with in-memory Room database |
| `app/src/test/java/com/substrack/ui/SubsTrackScreenTest.kt` | UI composable tests (Compose) |
| `app/src/test/java/com/substrack/SubscriptionTest.kt` | Entity business logic tests |

## Adding a Predefined Service

1. Open `app/src/main/java/com/substrack/data/PredefinedService.kt`
2. Add a new `object` in the appropriate category:

```kotlin
object MyNewService : PredefinedService("My Service", "ic_service_my_service")
```

3. Add icon drawable to `app/src/main/res/drawable/icons/ic_service_my_service.xml`
4. Add to the `all` list in `companion object`:

```kotlin
val all: List<PredefinedService> = listOf(
    // ... existing entries ...
    MyNewService
)
```

## Adding a New Contract Duration Type

1. Update `ContractDurationType` enum in `Subscription.kt`:

```kotlin
enum class ContractDurationType {
    DAYS, MONTHS, YEARS, SPECIFIC_DATE, INDEFINITE,
    WEEKS  // New type
}
```

2. Add calculation logic to `getContractExpirationDate()`:

```kotlin
ContractDurationType.WEEKS -> {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
    cal.add(java.util.Calendar.WEEK_OF_YEAR, contractDurationValue)
    cal.timeInMillis
}
```

3. Add to `calculatePaymentsInContract()` and `getNextPaymentDate()`:

```kotlin
PaymentFrequency.WEEKLY -> (contractDays / 7).toInt().coerceAtLeast(1)
// For WEEKS type calculations...
```

4. Update string resources in `strings.xml` if needed.

## Database Migrations

To add a new database version:

1. Increment `version` in `@Database` annotation:

```kotlin
@Database(entities = [Subscription::class, NotificationHistory::class], version = 14, exportSchema = true)
```

2. Create a migration object:

```kotlin
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subscriptions ADD COLUMN new_column TEXT DEFAULT ''")
    }
}
```

3. Add migration to `getDatabase()`:

```kotlin
.addMigrations(MIGRATION_1_2, MIGRATION_2_3, ..., MIGRATION_13_14)
```

4. Update the entity data class with new field(s).
5. Run `./gradlew assembleDebug` to verify the migration compiles.

## Adding a New Worker

1. Create a class extending `Worker` in `app/src/main/java/com/substrack/workers/`:

```kotlin
class MyWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        // Perform background work
        return Result.success()
    }
}
```

2. Configure WorkManager in `SubsTrackApp` or `MainActivity`:

```kotlin
val workRequest = PeriodicWorkRequestBuilder<MyWorker>(12, TimeUnit.HOURS)
    .build()
WorkManager.getInstance(context).enqueueUniqueWork(
    "my_worker",
    ExistingPeriodicWorkPolicy.KEEP,
    workRequest
)
```

## Adding a New Reminder Phase

1. Update `ReminderNotificationChannels` object in `ReminderConfig.kt`:

```kotlin
const val MY_PHASE = "reminder_my_phase"
const val MY_PHASE_NAME = "My Phase Notifications"
const val MY_PHASE_DESC = "Description of my phase"
```

2. Add phase definition in `ReminderPhaseDef` list:

```kotlin
ReminderPhaseDef(
    daysBeforeExpiry = 14,
    label = "14 Days Before",
    channelId = ReminderNotificationChannels.MY_PHASE
)
```

3. Update `ReminderNotificationWorker` to handle the new phase.

## Notification Customization

### Adding a New Action Button

1. Define action code in `NotificationHelper.kt`:

```kotlin
const val ACTION_NEW_ACTION = 103
```

2. Add PendingIntent:

```kotlin
val newActionIntent = Intent(context, NotificationActionReceiver::class.java).apply {
    action = "NEW_ACTION_${subscription.id}"
    putExtra("SUBSCRIPTION_ID", subscription.id)
}
val pendingIntent = PendingIntent.getBroadcast(
    context, ACTION_NEW_ACTION + subscription.id.toInt(),
    newActionIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)
builder.addAction(0, context.getString(R.string.notification_action_new), pendingIntent)
```

3. Handle in `NotificationActionReceiver.onReceive()`:

```kotlin
action.startsWith("NEW_ACTION_") -> { /* handle */ }
```

### Adding a New Notification Channel

1. Add constants and channel creation in `NotificationHelper.createNotificationChannel()`.
2. Reference the new channel ID when building notifications.

## Theme Customization

The app uses a custom dark theme defined in `SubsTrackTheme` object within `MainActivity.kt`:

```kotlin
object SubsTrackTheme {
    val DarkColorScheme = darkColorScheme(
        primary = Color(0xFFBB86FC),
        secondary = Color(0xFF03DAC5),
        background = Color(0xFF121212),
        surface = Color(0xFF1E1E1E),
        onPrimary = Color.White,
        onSecondary = Color.White,
        onError = Color(0xFFCF667A),
        error = Color(0xFFCF667A),
    )
}
```

Change colors directly in this object or switch to `lightColorScheme` for light mode.

## Common Tasks

### Debugging Database Issues

```kotlin
// Enable Room debug queries in logs
// Add to build.gradle.kts debug block:
// .addCallback(object : Callback() {
//     override fun onOpen(db: SupportSQLiteDatabase) {
//         db.execSQL("PRAGMA foreign_keys=ON")
//     }
// })
```

### Testing WorkManager

```kotlin
// In tests, use TestWorkManager
val configuration = Configuration.Builder()
    .setMinimumLoggingLevel(android.util.Log.DEBUG)
    .build()
TestWorkManager.initialize(context, configuration)
```

## Code Style

- **Kotlin style**: Follow standard Kotlin conventions (kotlinlang.org/docs/coding-conventions.html)
- **Naming**: camelCase for variables/functions, PascalCase for classes/types
- **Comments**: Inline KDoc for public APIs; file-level comments for major sections
- **Line length**: 120 characters max
- **Imports**: Grouped by standard library, androidx, third-party, project

## Troubleshooting

### Build Errors

| Issue | Solution |
|-------|----------|
| "KSP not found" | Ensure `com.google.devtools.ksp` plugin is applied in build.gradle.kts |
| "Min SDK too low" | Verify minSdk = 24 in defaultConfig |
| Compose compilation errors | Check Compose BOM version matches dependencies |

### Runtime Issues

| Issue | Solution |
|-------|----------|
| Notifications not appearing | Check WorkManager logs: `adb shell dumpsys job` |
| Database migration fails | Verify SQL syntax in Migration.migrate() |
| ViewModel state not updating | Confirm DAO returns Flow, collectAsState is used in composable |

## Version History

| Version | Date | Changes |
|---------|------|---------|
| 1.0 | Initial | Base subscription tracking with Room database |
| 1.0+ | Ongoing | Multi-migration evolution (v1 → v13) |
| 1.3 | Current | Added reminder/notification system with history tracking |
| 1.1.0 | 2026-12 | Encrypted backups (AES-256-GCM), event history clear, notification fixes |
| 1.2.0 | 2026-12-25 | Reminder time-of-day (DB migration 21→22), dashboard/card UX optimization batch (amount clipping, compact cards, locale-aware dates, VM-centralized sorting/currency, loading state), reminder status glyphs with TalkBack support |
