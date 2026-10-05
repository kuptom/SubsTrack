# SubsTrack - Architecture Documentation

## Overview

SubsTrack follows the **MVVM (Model-View-ViewModel)** architecture pattern with a single Activity, Application class for dependency initialization, and a comprehensive data layer built on Room.

```
┌─────────────────────────────────────────────────────────────┐
│                     UI Layer (Compose)                      │
│  ┌─────────────┐  ┌──────────────┐  ┌──────────────────┐   │
│  │ MainActivity│  │ SubsTrackApp │  │ Composable UI    │   │
│  │             │  │              │  │ (AlertCard,      │   │
│  │             │  │              │  │  SubscriptionList)│   │
│  └──────┬──────┘  └──────────────┘  └──────────────────┘   │
├─────────┼───────────────────────────────────────────────────┤
│         │                                                   │
│    ViewModel                        Flow-based state        │
│  ┌──────────────────────────────────────────────┐          │
│  │ SubscriptionViewModel                        │          │
│  │ - subscriptions: Flow<List<Subscription>>   │          │
│  │ - totalAnnualCost: Flow<Double>             │          │
│  │ - currencyGroupedTotals: Flow<Map>          │          │
│  │ - activeCurrencyCount: Flow<Int>            │          │
│  └──────────────┬───────────────────────────────┘          │
├─────────────────┼───────────────────────────────────────────┤
│                 │                                           │
│    Data Layer                                   Background   │
│  ┌──────────────┴──────────┐    ┌────────────────────────┐ │
│  │ SubscriptionDao         │    │ ProlongationCheckWorker│ │
│  │ - getAllSubscriptions() │    │ (WorkManager, 12h)     │ │
│  │ - insert/update/delete  │    │                        │ │
│  └──────────┬──────────────┘    │ NotificationHelper     │ │
│             │                   └────────────────────────┘ │
│    Room Database (SQLite)                                    │
│  ┌──────────────────────────────────────────────┐          │
│  │ subscriptions table (version 13)             │          │
│  │ notification_history table                     │          │
│  └──────────────────────────────────────────────┘          │
└─────────────────────────────────────────────────────────────┘
```

## Component Breakdown

### 1. Application Class (`SubsTrackApp`)

**Purpose**: Global singleton providing database and ViewModel instances.

- Initializes `SubscriptionDatabase` via lazy delegation
- Creates `SubscriptionViewModel` with the database DAO
- Provides `getApp(Context)` companion method for accessing the instance from Activities and Workers

**Why**: Ensures a single database connection and ViewModel lifecycle across the app, critical for WorkManager background workers that need access to subscriptions.

### 2. Data Layer

#### Entity (`Subscription.kt`)

A data class annotated with `@Entity` representing a subscription record. Contains 16 fields including:
- Core fields: `id`, `name`, `paymentAmount`, `isActive`
- Date tracking: `startDate`, `contractEndDate`
- Duration config: `contractDurationType`, `contractDurationValue`
- Payment config: `paymentFrequency`, `currency`
- Notification state: `lastProlongationNotified`, `prolongationDismissedUntil`
- Reminder config: `reminderType`, `customReminderDays`
- Visual: `icon`

**Extension functions** in the same file provide business logic:
- `getAnnualCost()` - Calculates yearly cost based on payment frequency
- `getContractExpirationDate()` - Computes expiry from start + duration type
- `isWithinCancellationWindow()` - Checks if within reminder window
- `shouldShowProlongationNotification()` - Determines if a notification should fire
- `daysUntilNextPayment()`, `formatNextPaymentDate()`, etc.

#### DAO (`SubscriptionDao.kt`)

Room `@Dao` interface with:
- `getAllSubscriptions(): Flow<List<Subscription>>` - Reactive list, ordered by name
- `insert(Subscription): suspend Long` - Returns generated ID
- `update(Subscription): suspend Unit`
- `delete(Subscription): suspend Unit`
- `getSubscriptionById(Long): suspend Subscription?`

#### Database (`SubscriptionDatabase.kt`)

Room database with 6 migrations (v1 → v7):

| Migration | Changes |
|-----------|---------|
| 1→2 | Added `start_date`, `days_before_prolongation` |
| 2→3 | Added `payment_frequency`, `contract_duration_type`, `contract_duration_value`, `contract_end_date`; renamed `cost` → `payment_amount` |
| 3→4 | Added `icon` column |
| 4→5 | Replaced `days_before_prolongation` with `reminder_type` + `custom_reminder_days` (with data migration) |
| 5→6 | Added `currency` column |
| 6→7 | Added `last_prolongation_notified`, `prolongation_dismissed_until` |
| 7→8 | Added `last_notified_phase` column |
| 8→9 | Created `notification_history` table |
| 9→10 | Added `dismiss_duration` and `channel_id` to notification_history |
| 10→11 | Simplified reminder system — removed `reminder_type`/`custom_reminder_days`, added `reminder_config` JSON |
| 11→12 | Replaced `reminder_config` with `preset` enum (STANDARD/MINIMAL/EXTENDED) |
| 12→13 | Simplified further — replaced `preset` enum with `reminders_enabled` boolean toggle |

### 3. ViewModel (`SubscriptionViewModel`)

**Purpose**: Bridge between UI and data layer, exposing reactive state.

**State Flows**:
| Flow | Purpose |
|------|---------|
| `subscriptions` | All subscriptions (from DAO) |
| `totalAnnualCost` | Sum of all active subscriptions' annual costs |
| `currencyGroupedTotals` | Annual cost grouped by currency code |
| `activeCurrencyCount` | Number of distinct currencies |

**Methods**:
- `insert()`, `update()`, `delete()` - DAO operations on IO dispatcher
- `getSubscriptionById()` - Lookup by ID (used by NotificationActionReceiver)
- `getUpcomingProlongations()` - Filter subscriptions in cancellation window

### 4. UI Layer (`MainActivity.kt`)

Contains all Compose UI code (~2600 lines). Organized into composables:

| Composable | Purpose |
|-----------|---------|
| `SubsTrackApp` | Root composable; manages dialog states, orchestrates CRUD operations |
| `SubsTrackScreen` | Main scaffold with FAB, header, alert card, and subscription list |
| `AlertCard` | Warning card shown when subscriptions are approaching expiration |
| `CurrencyTotalsHeader` | Displays yearly costs grouped by currency |
| `SubscriptionList` | LazyColumn of `SubscriptionItem` cards |
| `SubscriptionItem` | Individual subscription card with icon, cost, and prolongation status |
| `EmptyState` | Shown when no subscriptions exist |

**Dialogs**:
- `AddSubscriptionDialog` - Form for creating new subscriptions
- `EditSubscriptionDialog` - Form for editing existing subscriptions (pre-filled)
- `DeleteConfirmationDialog` - Confirmation before deletion

**Theme**: Custom dark theme using Material 3 color scheme (purple primary, teal secondary).

### 5. Background Processing

#### ProlongationCheckWorker (`workers/`)

- Runs every **12 hours** via WorkManager
- Queries all active subscriptions
- For each, checks `shouldShowProlongationNotification()`
- If true, sends a notification via `NotificationHelper`
- Configured with `ExistingPeriodicWorkPolicy.KEEP` to preserve across restarts

#### NotificationHelper (`util/`)

Creates notifications with:
- **Two channels**: Standard (default importance) and Urgent (high priority, vibration) for contracts ending within 3 days
- **Action buttons**: Prolongate (marks as notified + clears dismissal), Snooze (dismisses until tomorrow noon)
- **Content Intent**: Opens MainActivity with subscription ID extra for direct navigation

#### NotificationActionReceiver (`receiver/`)

Broadcast receiver handling notification action buttons:
- `PROLONGATE_{id}` → Calls `markAsNotified()` + `clearDismissal()`
- `SNOOZE_{id}` → Calls `dismissUntilTomorrowNoon()`

Executes on IO dispatcher via CoroutineScope.

### 6. Supporting Classes

#### PredefinedService (`data/`)

Sealed class hierarchy with 24 predefined services:
- Streaming/Entertainment (Netflix, Spotify, YouTube, Amazon Prime Video, Disney+, HBO Max, etc.)
- Music/Audio (Apple Music, Deezer, Tidal, YouTube Music)
- Messaging/Social (Telegram Premium, Discord Nitro, Twitch Turbo)
- Gaming (Steam, Xbox Game Pass, PlayStation Plus, Nintendo Switch Online)
- Cloud/Productivity (Google One, iCloud+, Microsoft 365, Adobe Creative Cloud, Apple TV+)
- Custom ("Ostatní" - Other with no predefined icon)

#### SimpleActivity (`SimpleActivity.kt`)

Currently empty file — placeholder for future use.

### ReminderSystem (`scheduler/`, `workers/`, `receiver/`)

#### ReminderScheduler (`scheduler/`)

Manages alarm-based reminders for subscriptions. Uses Android `AlarmManager` to schedule exact-time reminders based on subscription contract end dates.

#### ReminderCheckWorker (`workers/`)

- Runs periodically via WorkManager
- Checks all active subscriptions for upcoming expiry dates
- Triggers reminder notifications based on `ReminderPhaseDef` definitions (7 days, 3 days, final)
- Records notification history in `NotificationHistory` table

#### ReminderNotificationWorker (`workers/`)

- Handles actual notification delivery
- Respects `ReminderConfig` settings (enabled, sound, vibration)
- Uses appropriate notification channels (general, urgent, final)
- Creates notifications with action buttons

#### ReminderAlarmReceiver (`receiver/`)

Broadcast receiver handling reminder-specific actions:
- Handles snooze, dismiss, and acknowledge actions
- Updates `NotificationHistory` with acknowledgment status
- Schedules next reminder phase if needed

#### NotificationHistory (`data/`)

Entity tracking all sent notifications:
- `subscriptionId` - Foreign key to subscriptions
- `phase` - Reminder phase (7 days, 3 days, final)
- `sentAt` - Timestamp when notification was sent
- `acknowledged` - Whether user acknowledged the notification
- `userAction` - Action taken (prolong, snooze, dismiss)
- `actionDetails` - Additional context (e.g., "prolonged by 1 month")
- `snoozeUntil` - When snooze expires
- `dismissDuration` - Days of dismissal
- `channelId` - Which notification channel was used

#### ReminderConfig (`data/`)

Simple configuration class for reminder settings:
- `enabled` - Master toggle for reminders
- `soundEnabled` - Whether to play sound
- `vibrationEnabled` - Whether to vibrate on notification

**Extension functions** in `ReminderConfig.kt`:
- `ReminderPhaseDef` - Defines reminder phases with days before expiry, label, and channel ID
- `ReminderNotificationChannels` - Object defining notification channel constants (general, urgent, final)

### 4. UI Layer (`MainActivity.kt`)

Contains all Compose UI code (~2600 lines). Organized into composables:

| Composable | Purpose |
|-----------|---------|
| `SubsTrackApp` | Root composable; manages dialog states, orchestrates CRUD operations |
| `SubsTrackScreen` | Main scaffold with FAB, header, alert card, and subscription list |
| `AlertCard` | Warning card shown when subscriptions are approaching expiration |
| `CurrencyTotalsHeader` | Displays yearly costs grouped by currency |
| `SubscriptionList` | LazyColumn of `SubscriptionItem` cards |
| `SubscriptionItem` | Individual subscription card with icon, cost, and prolongation status |
| `EmptyState` | Shown when no subscriptions exist |
| `ReminderHistoryScreen` | Displays history of sent notifications with acknowledge/snooze actions |
| `ReminderSettingsDialog` | Dialog for configuring reminder settings (enabled, sound, vibration) |

**Dialogs**:
- `AddSubscriptionDialog` - Form for creating new subscriptions
- `EditSubscriptionDialog` - Form for editing existing subscriptions (pre-filled)
- `DeleteConfirmationDialog` - Confirmation before deletion
- `ReminderSettingsDialog` - Configure reminder sound/vibration settings

## Data Flow

```
User Action (Add/Edit/Delete)
    │
    ▼
MainActivity Composable
    │
    ▼
CoroutineScope.launch { viewModel.insert/update/delete(...) }
    │
    ▼
ViewModel → DAO → Room Database
    │
    ▼
Flow emission (reactive update)
    │
    ▼
collectAsState() in Composables
    │
    ▼
UI re-composition with new data
```

## Notification Flow

```
WorkManager (12h interval)
    │
    ▼
ProlongationCheckWorker.doWork()
    │
    ▼
ViewModel.subscriptionsFlow.first()
    │
    ▼
For each subscription:
  shouldShowProlongationNotification() → true?
    │
    ▼
NotificationHelper.sendProlongationReminder(context, subscription)
    │
    ▼
NotificationManager.notify(id, notification)
    │
    ├── User taps notification → MainActivity opens
    ├── User taps "Prolongate" → NotificationActionReceiver → markAsNotified()
    └── User taps "Snooze" → NotificationActionReceiver → dismissUntilTomorrowNoon()
```

## Reminder Notification Flow

```
WorkManager (periodic check)
    │
    ▼
ReminderCheckWorker.doWork()
    │
    ▼
Query active subscriptions
    │
    ▼
For each subscription:
  Check days until contract expiry
    │
    ├── 7 days before → Phase: 7_DAYS
    ├── 3 days before → Phase: 3_DAYS
    └── Final day → Phase: FINAL
    │
    ▼
ReminderNotificationWorker.scheduleNotification(subscription, phase)
    │
    ▼
NotificationHelper.sendReminderNotification(context, subscription, phase)
    │
    ▼
NotificationManager.notify(id, notification)
    │
    ├── User taps notification → MainActivity opens
    ├── User taps action → ReminderAlarmReceiver → Update history
    ├── User taps "Snooze" → ReminderAlarmReceiver → Schedule next phase
    └── User taps "Dismiss" → ReminderAlarmReceiver → Record dismissal
    │
    ▼
Insert record into NotificationHistory table
```

## Key Design Decisions

1. **Single Activity Architecture**: All UI in one file to minimize complexity. Future refactoring to Multi-Activity is possible but not yet needed.

2. **Flow-based State**: Room DAO returns `Flow<List<Subscription>>`, enabling automatic UI updates without manual observers.

3. **Application-level ViewModel**: Shared between MainActivity and WorkManager. Ensures the same data instance is used in both foreground and background.

4. **Contract Duration Types**: Flexible model supporting days/months/years/specific-date/indefinite, with helper functions for conversion and calculation.

5. **Notification State Tracking**: `lastProlongationNotified` (ms timestamp) prevents duplicate daily notifications; `prolongationDismissedUntil` enables temporary snoozing without losing the subscription's cancellation window tracking.

6. **Currency Separation**: Annual costs are grouped by currency rather than summed across currencies, since exchange rates would add complexity and potential inaccuracy.
