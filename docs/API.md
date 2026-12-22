# SubsTrack — API & Data Model Documentation

## Database Schema (Room, version 21)

Database: `subscription_database` (`SubscriptionDatabase.kt`). Migrations v1 → v21 are
registered explicitly; there is no destructive fallback (a missing migration throws
`IllegalStateException` on open).

### Table: `subscriptions`

| Column | Type | Default | Description |
|--------|------|---------|-------------|
| `id` | INTEGER | AUTOINCREMENT | Primary key |
| `name` | TEXT | `''` | Subscription/service name |
| `payment_amount` | REAL | `0.0` | Cost per payment period |
| `status` | TEXT | `'ACTIVE'` | Lifecycle state: `ACTIVE` / `SUSPENDED` / `TERMINATED` |
| `start_date` | INTEGER | current ms | Contract start timestamp |
| `payment_frequency` | TEXT | `'MONTHLY'` | How often user pays |
| `contract_duration_type` | TEXT | `'MONTHS'` | Contract duration type |
| `contract_duration_value` | INTEGER | `1` | Duration value (days/months/years) |
| `contract_end_date` | INTEGER | NULL | Specific end date (when type=SPECIFIC_DATE) |
| `icon` | TEXT | `''` | Icon resource name or emoji |
| `currency` | TEXT | `'CZK'` | ISO 4217 currency code |
| `dismissed_until` | INTEGER | NULL | Snooze/dismissal timestamp (ms), clamped to contract expiry |
| `last_notified_date` | INTEGER | NULL | Timestamp of the last reminder notification sent |
| `reminders_enabled` | INTEGER | `1` | Whether reminders are enabled for this subscription |
| `reminder_type` | TEXT | `'TWO_WEEKS'` | Legacy reminder preset (backward compatibility only) |
| `custom_reminder_days` | INTEGER | NULL | Legacy custom days (backward compatibility only) |
| `reminder_days_before` | INTEGER | `14` | Single-trigger reminder: days before expiry the reminder fires |
| `reminder_time_hour` | INTEGER | `12` | Hour of day (0–23) at which the reminder notification is sent |
| `reminder_interval_value` | INTEGER | NULL | Periodic reminder interval magnitude (INDEFINITE contracts); NULL = none |
| `reminder_interval_unit` | TEXT | `'MONTHS'` | Unit of `reminder_interval_value`: `DAYS` / `WEEKS` / `MONTHS` / `YEARS` |
| `reminder_interval_months` | INTEGER | NULL | DEPRECATED alias of `reminder_interval_value` (kept for UI/backward compatibility) |

`Subscription.isActive` is a computed convenience flag (`status == ACTIVE`), not a column.

### Table: `subscription_events`

Unified event history ("Historie událostí"). Records reminder notifications, reminder
actions, and subscription lifecycle events. **No foreign key** to `subscriptions` — events
survive subscription deletion; `subscription_name` keeps a name snapshot.

| Column | Type | Default | Description |
|--------|------|---------|-------------|
| `id` | INTEGER | AUTOINCREMENT | Primary key |
| `subscription_id` | INTEGER | NULL | Subscription id (snapshot; no FK, may dangle after deletion) |
| `subscription_name` | TEXT | — | Name snapshot at event time |
| `event_type` | TEXT | — | `SubscriptionEventType` enum name |
| `timestamp` | INTEGER | current ms | When the event occurred |
| `details` | TEXT | NULL | Additional context (localized, e.g. snooze target date) |

Indexes: `subscription_id`, `timestamp`.

The database contains only these two tables (all legacy phase-based history tables were
dropped in migration v17→v18).

### Enums (stored as TEXT enum names)

**SubscriptionStatus**: `ACTIVE`, `SUSPENDED`, `TERMINATED`
(SUSPENDED = time-interrupted/resumable, TERMINATED = permanently ended/restorable; both excluded from reminders and active totals)

**PaymentFrequency**: `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`

**ContractDurationType**: `DAYS`, `MONTHS`, `YEARS`, `SPECIFIC_DATE`, `INDEFINITE`

**ReminderIntervalUnit**: `DAYS`, `WEEKS`, `MONTHS`, `YEARS`

**ReminderType** (legacy preset): `ONE_WEEK`, `TWO_WEEKS`, `THIRTY_DAYS`, `SIXTY_DAYS`, `CUSTOM`
(presets map to days via `getReminderDays`; `reminderDaysBefore` is the single source of truth for the lead time)

**SubscriptionEventType**: `CREATED`, `EDITED`, `SUSPENDED`, `RESUMED`, `TERMINATED`, `RESTORED`, `DELETED`, `REMINDER_SENT`, `REMINDER_ACTION`, `REMINDER_CONFIG`

**NotificationAction** (history details classification): `NONE`, `SNOOZE`, `PROLONGATE`, `TERMINATE`, `REACTIVATE` (legacy), `RESTORE`, `DISMISS`

**Currency**: `CZK`, `EUR`, `USD`, `GBP`, `PLN`, `CHF`, `HUF` (with `symbol`, `code`, `flag` and `format(amount)`; `fromCode(code)` falls back to CZK)

## DAO API

### `SubscriptionDao`

```kotlin
// Reactive, ordered by name
fun getAllSubscriptions(): Flow<List<Subscription>>

suspend fun insert(subscription: Subscription): Long          // OnConflictStrategy.REPLACE
suspend fun update(subscription: Subscription)
suspend fun delete(subscription: Subscription)
suspend fun getSubscriptionById(id: Long): Subscription?

// ACTIVE subscriptions within cancellation window, ordered by expiry
fun getActiveSubscriptionsOrderedByExpiry(): Flow<List<Subscription>>

// ACTIVE subscriptions expiring within a day range
fun getSubscriptionsWithinDays(minDays: Int, maxDays: Int): Flow<List<Subscription>>

// Backup/restore support
suspend fun deleteAllSubscriptionsForBackup(): Int
suspend fun insertSubscriptionRow(...): Long                  // explicit-id INSERT for import transactions
suspend fun replaceAllAndImport(subscriptions: List<Subscription>): ImportCounts  // @Transaction
suspend fun mergeAllImports(subscriptionsToInsert: List<Subscription>): ImportCounts // @Transaction
```

`ImportCounts(subscriptions: Int)` — result of atomic backup import transactions.

### `SubscriptionEventDao`

```kotlin
fun getAllEvents(): Flow<List<SubscriptionEvent>>                     // newest first
fun getEventsBySubscription(subscriptionId: Long): Flow<List<SubscriptionEvent>>
suspend fun insert(event: SubscriptionEvent)
suspend fun deleteAll()

// Backup support
suspend fun getAllEventsForBackup(): List<SubscriptionEvent>
suspend fun getAllEventIds(): List<Long>
suspend fun deleteAllEventsForBackup(): Int
suspend fun insertEventRow(...): Long                                  // INSERT OR REPLACE, explicit id
suspend fun replaceAllEventsAndImport(events: List<SubscriptionEvent>): Int  // @Transaction
suspend fun mergeEventsImport(events: List<SubscriptionEvent>): Int          // @Transaction
```

## ViewModel API (`SubscriptionViewModel`)

### State / Flows

```kotlin
val subscriptions: Flow<List<Subscription>>              // reactive list (StateFlow-backed)
val subscriptionsFlow: Flow<List<Subscription>>           // alias used by background workers
val allEvents: Flow<List<SubscriptionEvent>>              // event history (newest first)
val sortOption: StateFlow<SortOption>                     // persisted sort
val filterOption: StateFlow<SubscriptionFilter>           // persisted filter (statuses/currencies/expiry)
val currencyGroupedTotals: Flow<Map<String, Double>>      // annualized cost per currency (active only)
val activeCurrencyCount: Flow<Int>
val dashboardAggregates: StateFlow<DashboardAggregates>   // pre-computed dashboard data
```

`DashboardAggregates` (see `DashboardAggregates.kt` / `DashboardAggregation.compute`) is
computed in the ViewModel from subscriptions + exchange-rate preferences, so dashboard
composables only render: active subscriptions, per-currency monthly totals (raw and
converted to the user-selected base currency), top-3 lists, weekly/monthly/yearly/lifetime
accrual figures, and per-period top-cost lists.

### Methods

```kotlin
suspend fun insert(subscription: Subscription): Long       // + CREATED event
suspend fun update(subscription: Subscription)             // no event (internal mutations)
suspend fun editSubscription(subscription: Subscription)   // user edit + EDITED event
suspend fun delete(subscription: Subscription)             // + DELETED event
suspend fun getSubscriptionById(id: Long): Subscription?
suspend fun getUpcomingProlongations(): List<Subscription>
suspend fun getDaysUntilContractExpiry(subscription: Subscription): Int

// Status lifecycle (each records a history event)
suspend fun suspendSubscription(subscriptionId: Long)      // ACTIVE → SUSPENDED
suspend fun resumeSubscription(subscriptionId: Long)       // SUSPENDED → ACTIVE
suspend fun terminateSubscription(subscriptionId: Long)    // ACTIVE/SUSPENDED → TERMINATED
suspend fun restoreSubscription(subscriptionId: Long)      // TERMINATED → ACTIVE (clears snooze)

// Snooze / dismiss
suspend fun snoozeUntil(subscriptionId: Long, untilMillis: Long): Long?  // clamped to expiry; REMINDER_ACTION event
suspend fun snoozeUntilTomorrow(subscriptionId: Long): Long?             // tomorrow at reminderTimeHour
suspend fun cancelSnooze(subscriptionId: Long)

// Prolongate
suspend fun prolongateSubscription(subscriptionId: Long): Boolean                    // +1 full contract period
suspend fun prolongateUntil(subscriptionId: Long, newEndDateMillis: Long): Boolean   // explicit new end date

// Worker helper
suspend fun getActiveSubscriptionsForReminders(): List<Subscription>
suspend fun markNotificationSent(subscriptionId: Long)     // markAsNotified + REMINDER_SENT event

// Reminder settings (each records REMINDER_CONFIG event)
suspend fun getReminderConfig(subscriptionId: Long): ReminderConfig
suspend fun updateReminderConfig(subscriptionId: Long, config: ReminderConfig)
suspend fun updateReminderType(subscriptionId: Long, reminderType: ReminderType)
suspend fun setReminderDaysBefore(subscriptionId: Long, days: Int)
suspend fun setReminderTimeHour(subscriptionId: Long, hour: Int)
suspend fun updateReminderSettings(subscriptionId: Long, daysBefore: Int, timeHour: Int)
suspend fun updateReminderInterval(subscriptionId: Long, value: Int?, unit: ReminderIntervalUnit)
suspend fun updateReminderInterval(subscriptionId: Long, months: Int?)  // legacy MONTHS overload

// Sort / filter
fun setSortKey(key: SortKey)
fun setSortDirection(direction: SortDirection)
fun toggleStatusFilter(status: SubscriptionStatus)
fun toggleCurrencyFilter(code: String)
fun toggleExpiryFilter(state: ExpiryState)
fun clearStatusFilter()
fun resetFilters()
```

The optional `eventDao` constructor parameter may be null (unit tests); event recording is
a no-op when it is absent.

## Entity Extension Functions (`Subscription.kt`)

### Calculation Functions

| Function | Returns | Description |
|----------|---------|-------------|
| `getAnnualCost()` | `Double` | Annual cost accounting for contract duration |
| `getContractDurationMonths()` | `Int` | Contract duration in months (Int.MAX_VALUE for INDEFINITE) |
| `getRealMonthlyCost()` | `Double` | Monthly cost normalized by payment frequency |
| `getContractTotalCost()` | `Double` | Total cost over the contract period |
| `getAnnualizedCost()` | `Double` | Cost converted to 12 months |
| `getContractExpirationDate()` | `Long` | Expiry timestamp based on duration type |
| `calculatePaymentsInContract()` | `Int` | Number of payments within contract period |
| `getNextPaymentDate()` | `Long` | Next payment date |
| `daysUntilNextPayment()` | `Int` | Days until next payment |
| `daysUntilContractExpiry()` | `Int` | Days until expiry (−1 for INDEFINITE) |
| `getReminderTriggerDayMillis()` | `Long?` | Single-trigger day: expiry − reminderDaysBefore (null for INDEFINITE) |
| `getPeriodicReminderTriggerDayMillis()` | `Long?` | Periodic trigger day: next anniversary − reminderDaysBefore (null unless periodic model) |

### Reminder State Functions

| Function | Returns | Description |
|----------|---------|-------------|
| `isRemindersEnabled()` | `Boolean` | remindersEnabled AND not INDEFINITE |
| `hasPeriodicReminders()` | `Boolean` | remindersEnabled AND INDEFINITE AND positive reminderIntervalValue |
| `isReminderActive()` | `Boolean` | Shared gate: periodic → always true; legacy → reminders enabled, not expired, within reminderDaysBefore window |
| `isSnoozed(nowMillis)` | `Boolean` | dismissedUntil set and in the future |
| `isWithinCancellationWindow()` | `Boolean` | Within 0..30 days of expiry with reminders enabled |
| `getReminderConfig()` | `ReminderConfig` | `ReminderConfig(enabled = remindersEnabled)` |

### Mutator Functions (return updated copies)

| Function | Returns | Description |
|----------|---------|-------------|
| `markAsNotified()` | `Subscription` | Sets `lastNotifiedDate = now`, clears dismissal |
| `clearDismissal()` | `Subscription` | Clears `dismissedUntil` |
| `dismissUntil(dateMillis)` | `Subscription` | Sets dismissal clamped to expiry; past timestamp clears it |
| `clampDismissalUntil(untilMillis)` | `Long` | Clamps a timestamp to expiry start-of-day (INDEFINITE: unchanged) |
| `prolongedByContractPeriod()` | `Subscription` | Extends by one full contract period; clears dismissal and last-notified |

### Helper Functions

| Function | Returns | Description |
|----------|---------|-------------|
| `formatNextPaymentDate()` | `String` | Formatted next payment date |
| `formatContractExpiryDate()` | `String` | Formatted contract expiry date |

## Reminder Configuration

### ReminderConfig (`ReminderConfig.kt`)

| Field | Type | Default | Description |
|-------|------|---------|-------------|
| `enabled` | Boolean | `true` | Toggle for reminders (persisted as `Subscription.remindersEnabled`) |

Sound/vibration toggles were removed — only this one field is persisted.

### ReminderModel

Two reminder models, selected per subscription:

1. **Single trigger** (finite contracts): one AlarmManager alarm at
   expiry − `reminderDaysBefore` days, at `reminderTimeHour`. `reminderDaysBefore` is the
   single source of truth; the legacy `reminderType`/`customReminderDays` columns exist for
   migration/backward compatibility only.
2. **Periodic** (INDEFINITE contracts with positive `reminderIntervalValue`): reminder fires
   every N `reminderIntervalUnit` periods, anchored on anniversaries of `startDate`, minus
   `reminderDaysBefore`, at `reminderTimeHour`.

### ReminderNotificationChannels

| Constant | Value | Description |
|----------|-------|-------------|
| `GENERAL` | `"reminder_general"` | Single general reminder channel (phase-based urgent/final channels were removed) |

### ReminderGate (`ReminderGate.kt`)

Shared gating helpers used by worker, receiver and scheduler: dismissal boundary
(`isDismissedPastTodayReminder` — strict `>`, a snooze exactly at the reminder moment does
NOT suppress), `isNotifiedToday`, and `reminderMomentToday`.

## Notification System API

### Channels

| Channel ID | Importance | Used When |
|-----------|------------|-----------|
| `reminder_general` | DEFAULT | All reminder notifications (single channel; vibration and lights enabled) |

### Actions (`NotificationHelper` constants)

| Constant | Effect |
|----------|--------|
| `ACTION_OPEN` | Launch the app (handled directly, no coroutine) |
| `ACTION_SNOOZE` | Dismiss until tomorrow at `reminderTimeHour`, re-arm alarm |
| `ACTION_TERMINATE` | Show terminate-confirmation notification (two-step cancel) |
| `ACTION_CONFIRM_TERMINATE` | Terminate subscription + send undo notification |
| `ACTION_KEEP` | Dismiss only the confirmation notification |
| `ACTION_RESTORE` | Restore a terminated subscription (undo) |
| `ACTION_SEND_NOTIFICATION` | Alarm-fired action: NotificationActionReceiver sends the reminder directly |
| `ACTION_DISABLE_REMINDERS` | Permanently disable reminders for the subscription + cancel alarm |

All broadcast actions target `NotificationActionReceiver` with a
`SUBSCRIPTION_ID` extra. PendingIntent request codes:
`10_000_000 + subscriptionId * 16 + actionIndex`.

Notification ids: reminders use the subscription id; group summary id `100_000_000`;
termination undo ids start at `200_000_000`; terminate-confirmation ids start at
`300_000_000`. All reminders share the group key `subscription_reminders`.

### Scheduling (`ReminderScheduler`)

- `getReminderTriggerMillis(subscription)` — resolves the trigger timestamp (single-trigger or periodic), applying dismissal and reminder-time checks; returns null when nothing should fire.
- `scheduleReminder(context, id, triggerMillis)` — exact alarm (falls back to `setAndAllowWhileIdle` on API 31+ without exact-alarm permission).
- `scheduleReminderAfterSnooze(...)` — re-arms the alarm at the dismissal timestamp.
- `scheduleAllReminders` / `cancelAllReminders` / `rescheduleAfterImport` — bulk operations.

`ProlongationCheckWorker` (WorkManager, every 12 hours, unique name `prolongation_check`,
`KEEP` policy) is a fallback safety net for alarms lost to reboot/Doze/permissions; its
gating mirrors `NotificationActionReceiver` (reminder window, reminder time, snooze,
already-notified-today).

## Dependency Versions

| Library | Version |
|---------|---------|
| Android Core KTX | 1.20.0 |
| AppCompat | 1.8.0 |
| Material | 1.14.0 |
| Compose BOM | 2026.12.00 |
| Compose UI | (BOM) |
| Material 3 | (BOM) |
| Activity Compose | 1.13.1 |
| Room | 2.8.5 |
| Lifecycle (Compose) | 2.11.1 |
| WorkManager | 2.12.0 |
| Gson | 2.15.0 |
| Core library desugaring | 2.1.5 |

## Testing Stack

| Library | Version | Purpose |
|---------|---------|---------|
| JUnit 4 | 4.13.2 | Unit testing framework |
| Room Testing | 2.8.5 | In-memory database for DAO tests |
| SQLite JDBC (xerial) | 3.55.0.0 | Real SQLite engine for migration execution tests |
| Kotlinx Coroutines Test | 1.11.0 | Coroutine dispatchers |
| Turbine | 1.2.1 | Flow testing assertions |
| Compose UI Test | (BOM) | UI component testing |

## Predefined Services

```kotlin
sealed class PredefinedService(val name: String, val iconResourceName: String) {
    object Netflix : PredefinedService("Netflix", "ic_service_netflix")
    object Spotify : PredefinedService("Spotify", "ic_service_spotify")
    // ... 24 total entries

    companion object {
        val all: List<PredefinedService>
        fun fromName(name: String): PredefinedService?
        fun isPredefinedIcon(icon: String): Boolean
    }
}
```