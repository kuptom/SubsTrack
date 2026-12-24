# SubsTrack — Architecture Documentation

## Overview

SubsTrack follows the **MVVM (Model-View-ViewModel)** architecture pattern with a single
Activity, an Application class for dependency initialization, a Room data layer
(version 21), a ViewModel-held `DashboardAggregation`, and background work via WorkManager
plus per-subscription AlarmManager alarms.

```
┌──────────────────────────────────────────────────────────────────────┐
│                        UI Layer (Compose, Material 3)                │
│  MainActivity ── DashboardSection/Pages/Widgets ── Settings/Forms    │
│  SubscriptionActionsSheet ── EventHistoryScreen ── BackupScreen       │
├──────────────────────────────────────────────────────────────────────┤
│                        ViewModel Layer                               │
│  SubscriptionViewModel (Flow/StateFlow state)                        │
│  DashboardAggregation → DashboardAggregates (computed, render-only)  │
├──────────────────────────────────────────────────────────────────────┤
│                        Data Layer                                    │
│  SubscriptionDao            SubscriptionEventDao                    │
│  Subscription (v21)         SubscriptionEvent (history)             │
│  Room "subscription_database", version 21, migrations v1→v21        │
├──────────────────────────────────────────────────────────────────────┤
│                        Background / System                          │
│  ReminderScheduler (AlarmManager, single-trigger + periodic)         │
│  ProlongationCheckWorker (WorkManager, 12 h fallback)                │
│  NotificationActionReceiver, BootCompletedReceiver                   │
│  NotificationHelper (single general channel)                         │
└──────────────────────────────────────────────────────────────────────┘
```

## Component Breakdown

### 1. Application Class (`SubsTrackApp`)

- Lazily initializes `SubscriptionDatabase` and `SubscriptionViewModel` (wiring both the
  subscription DAO and the optional event DAO).
- Creates notification channels and applies the persisted language/theme at startup
  (`AppCompatDelegate` night-mode synchronization).
- Provides `getApp(Context)` for accessing the instance from Activities and Workers.

### 2. Data Layer

#### Entity (`Subscription.kt`)

`@Entity(tableName = "subscriptions")` data class. Key fields:
- Identity: `id`, `name`, `icon`
- Cost: `paymentAmount`, `paymentFrequency`, `currency`
- Lifecycle: `status` (`ACTIVE` / `SUSPENDED` / `TERMINATED`; `isActive` is a computed flag)
- Contract: `startDate`, `contractDurationType`, `contractDurationValue`, `contractEndDate`
- Reminder: `remindersEnabled`, `reminderDaysBefore`, `reminderTimeHour`,
  `reminderIntervalValue` + `reminderIntervalUnit` (periodic, INDEFINITE contracts),
  plus legacy `reminderType`/`customReminderDays` and deprecated `reminderIntervalMonths`
  (compatibility aliases only)
- Notification state: `dismissedUntil`, `lastNotifiedDate`

Extension functions provide business logic: `getAnnualCost()`,
`getContractExpirationDate()`, `isWithinCancellationWindow()`,
`getReminderTriggerDayMillis()`, `getPeriodicReminderTriggerDayMillis()`,
`isReminderActive()`, `prolongedByContractPeriod()`, `dismissUntil()` (clamped), etc.

#### Event Entity (`SubscriptionEvent.kt`)

`@Entity(tableName = "subscription_events")` — unified event history ("Historie událostí"):
lifecycle events (CREATED/EDITED/SUSPENDED/RESUMED/TERMINATED/RESTORED/DELETED) plus
REMINDER_SENT, REMINDER_ACTION and REMINDER_CONFIG. Deliberately has **no foreign key**:
events survive subscription deletion; `subscriptionName` snapshots the name.

#### DAOs (`SubscriptionDao.kt`, `SubscriptionEventDao.kt`)

- `SubscriptionDao`: reactive `getAllSubscriptions()`, CRUD, expiry-ordered queries, and
  atomic backup import/merge transactions (`replaceAllAndImport`, `mergeAllImports`).
- `SubscriptionEventDao`: reactive event queries (newest first), insert, and backup
  import/merge transactions (`replaceAllEventsAndImport`, `mergeEventsImport`).

#### Database (`SubscriptionDatabase.kt`)

Room database, **version 21**, explicit migrations v1 → v21. Notable milestones:

| Migration | Changes |
|-----------|---------|
| 15→16 | `is_active` replaced by three-state `status` (ACTIVE/TERMINATED) |
| 16→17 | Created `subscription_events` table |
| 17→18 | Dropped legacy `notification_history` table |
| 18→19 | Single-trigger reminder columns: `reminder_days_before`, `reminder_time_hour` (backfilled from legacy presets) |
| 19→20 | Added `reminder_interval_months` (periodic reminders for INDEFINITE contracts) |
| 20→21 | Generalized interval: `reminder_interval_value` + `reminder_interval_unit` (deprecated `reminder_interval_months` kept as alias) |

There is no destructive fallback: a missing/failed migration throws on open; `getDatabase`
attempts a best-effort file backup + rebuild, and throws `IllegalStateException` if even
that fails.

### 3. ViewModel (`SubscriptionViewModel`)

**State**:
| Flow / StateFlow | Purpose |
|------|---------|
| `subscriptions`, `subscriptionsFlow` | All subscriptions (reactive, StateFlow-backed) |
| `allEvents` | Unified event history (newest first) |
| `sortOption`, `filterOption` | Persisted sort/filter state |
| `currencyGroupedTotals`, `activeCurrencyCount` | Annualized totals per currency (active only) |
| `dashboardAggregates` | Pre-computed `DashboardAggregates` via `DashboardAggregation.compute`, combining subscriptions + exchange-rate preferences (base currency + rates) |

**Methods**: CRUD (`insert`, `editSubscription`, `update`, `delete`) recording lifecycle
events; status transitions (`suspendSubscription`, `resumeSubscription`,
`terminateSubscription`, `restoreSubscription`); snooze handling
(`snoozeUntil`, `snoozeUntilTomorrow`, `cancelSnooze` — clamped to contract expiry);
prolongation (`prolongateSubscription`, `prolongateUntil`); reminder settings
(`setReminderDaysBefore`, `setReminderTimeHour`, `updateReminderInterval`, ...); worker
helpers (`getActiveSubscriptionsForReminders`, `markNotificationSent`).

The optional `eventDao` parameter may be null (unit tests); event recording is a no-op then.

### 4. UI Layer

Compose UI is split across focused files rather than one giant file:

| File | Purpose |
|-----------|---------|
| `MainActivity` | Scaffold, navigation, dialog orchestration |
| `DashboardSection` / `DashboardPages` / `DashboardWidgets` | Dashboard rendering (reads `DashboardAggregates`; no computation) |
| `SubscriptionActionsSheet` | Bottom sheet for subscription actions (snooze, prolong, terminate, restore) |
| `ui/settings/SettingsScreen` / `BackupScreen` / `EventHistoryScreen` / `DonationSheet` | Settings, backup/restore, event history |
| `ui/form/SubscriptionForm` | Add/edit form (also `ServicePicker`, `MonthGridCalendar`) |
| `ui/reminder/ReminderSettingsDialog` / `ReminderFormComponents` | Reminder configuration UI |
| `ui/list/SubscriptionList`, `ui/sort/SortFilterBottomSheet`, `ui/contract/ContractPeriodSelector`, `ui/MoneyInput` | Supporting UI components |

Theme (`ui/theme/AppTheme`) supports light/dark with Material 3 colors; language and theme
preferences are persisted and applied app-wide.

### 5. Background Processing

#### ReminderScheduler (`scheduler/`)

AlarmManager-based single reminder per subscription:
- Trigger = contract expiry − `reminderDaysBefore` days, at `reminderTimeHour`
  (DST-safe `Calendar`/`DateUtils` arithmetic).
- INDEFINITE contracts with a positive `reminderIntervalValue` use the **periodic model**:
  trigger = next anniversary of `startDate` − `reminderDaysBefore`, advancing whole
  intervals until the trigger falls in the future.
- Exact alarms (`setExactAndAllowWhileIdle`) when permitted; falls back to
  `setAndAllowWhileIdle` on API 31+ without exact-alarm permission.
- Snooze re-arms the alarm at the (expiry-clamped) dismissal timestamp.

#### ProlongationCheckWorker (`workers/`)

WorkManager periodic worker, every **12 hours** (unique name `prolongation_check`,
`ExistingPeriodicWorkPolicy.KEEP`). It is a fallback safety net for alarms lost to reboot,
Doze, or denied permissions: it re-checks all active subscriptions (single-trigger and
periodic), applies the same gates as the receiver (reminder window, reminder time, snooze,
already-notified-today via `ReminderGate`), sends notifications, and re-arms periodic
alarms.

#### NotificationActionReceiver (`receiver/`)

Broadcast receiver for all notification actions (extra `SUBSCRIPTION_ID`):
- `ACTION_SEND_NOTIFICATION` — alarm fired; gate-checks then sends the reminder directly
  (no app opening).
- `ACTION_SNOOZE` — dismiss until tomorrow at `reminderTimeHour`, re-arm alarm.
- `ACTION_DISABLE_REMINDERS` — permanently disable reminders + cancel alarm.
- `ACTION_TERMINATE` / `ACTION_CONFIRM_TERMINATE` / `ACTION_KEEP` — two-step termination
  flow with confirmation and undo notifications.
- `ACTION_RESTORE` — restore a terminated subscription.

#### BootCompletedReceiver (`receiver/`)

Re-schedules reminder alarms after device reboot.

(`ReminderAlarmReceiver.kt` remains as an empty legacy placeholder.)

### 6. Supporting Classes

- `PredefinedService` — 24 predefined services with drawable icons, plus an "Other" entry.
- `ReminderGate` — shared gating helpers (dismissal boundary, notified-today, reminder
  moment) used by worker, receiver and scheduler so semantics cannot drift.
- `ExchangeRatePreference` / `ExchangeRateCalculator` — user-selected base currency and
  fixed rates for dashboard conversion.
- `BackupManager` / `BackupDto` — atomic export/import of subscriptions and events.
- `BackupCrypto` — optional AES-256-GCM encryption of the export file (PBKDF2-HMAC-SHA256,
  210 000 iterations, random salt + IV); self-describing envelope, wrong password
  indistinguishable from corruption (AEAD).
- `SortPreference`, `FilterPreference`, `DashboardPreference`, `ThemePreference`,
  `LanguagePreference`, `CurrencyPreference` — SharedPreferences-backed preferences exposed
  as StateFlows.

## Data Flow

```
User Action (Add/Edit/Delete/Snooze/Terminate/...)
    │
    ▼
Compose UI / NotificationActionReceiver
    │
    ▼
SubscriptionViewModel (records subscription_events entries)
    │
    ▼
Room DAO → SQLite
    │
    ▼
Flow/StateFlow emissions → collectAsState() in composables
    │
    ▼
DashboardAggregation.compute → DashboardAggregates (dashboard composables render only)
```

## Reminder Flow

```
AlarmManager exact alarm (or WorkManager 12h fallback / BootCompletedReceiver re-arm)
    │
    ▼
NotificationActionReceiver (ACTION_SEND_NOTIFICATION) or ProlongationCheckWorker
    │  gate: reminder window + reminderTimeHour + snooze + already-notified-today
    ▼
NotificationHelper.sendReminder → reminder_general channel
    │
    ├── ACTION_SNOOZE → viewModel.snoozeUntil (clamped to expiry) → re-arm alarm
    ├── ACTION_DISABLE_REMINDERS → remindersEnabled = false + cancel alarm
    ├── ACTION_TERMINATE → confirmation → ACTION_CONFIRM_TERMINATE → terminate + undo notification
    └── sent → markNotificationSent → REMINDER_SENT history entry
            (periodic subscriptions: next-period alarm re-armed after firing)
```

## Key Design Decisions

1. **Single Activity, multi-file Compose UI**: one Activity keeps navigation simple; UI is
   split into focused composables. All filtering/summing/computation lives in the ViewModel
   (`DashboardAggregation`), never in composables.

2. **Flow-based state**: Room DAOs return `Flow`; the ViewModel exposes StateFlows, so UI
   updates reactively and background workers read fresh DB state.

3. **Unified event history**: `subscription_events` records both lifecycle and reminder
   events without a foreign key, so events survive deletion (name snapshot keeps them
   renderable).

4. **Two reminder models**: single-trigger for finite contracts (one AlarmManager alarm at
   expiry − `reminderDaysBefore`, at `reminderTimeHour`) and periodic reminders for
   INDEFINITE contracts (anniversary-based, `reminderIntervalValue`/`reminderIntervalUnit`).
   Legacy `reminderType`/`customReminderDays`/`reminderIntervalMonths` columns persist for
   backward compatibility only; shared `ReminderGate` semantics keep worker, receiver and
   scheduler in sync.

5. **AlarmManager + WorkManager**: alarms are the primary delivery mechanism; the periodic
   worker is a fallback for lost alarms. Snooze/dismissal timestamps are clamped to the
   contract expiry so a snooze can never swallow a reminder or leave a stale alarm armed.

6. **Currency separation**: totals stay per-currency; conversion to the user-selected base
   currency (fixed rates in `ExchangeRatePreference`) is applied only in
   `DashboardAggregation`, never mixing currencies within a single value.

7. **Safe migrations**: all migrations are explicit; no DROP/RENAME COLUMN (SQLite 3.35+
   requirement) and no destructive fallback — failures throw rather than silently dropping
   data. Room schemas are exported to `app/schemas` for migration validation.