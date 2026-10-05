# SubsTrack - API & Data Model Documentation

## Database Schema

### Table: `subscriptions`

| Column | Type | Default | Description |
|--------|------|---------|-------------|
| `id` | INTEGER | AUTOINCREMENT | Primary key |
| `name` | TEXT | `''` | Subscription/service name |
| `payment_amount` | REAL | `0.0` | Cost per payment period |
| `is_active` | INTEGER | `1` (true) | Whether subscription is active |
| `start_date` | INTEGER | current ms | Contract start timestamp |
| `reminder_type` | TEXT | `'TWO_WEEKS'` | Reminder timing type |
| `custom_reminder_days` | INTEGER | NULL | Custom reminder days (when type=CUSTOM) |
| `payment_frequency` | TEXT | `'MONTHLY'` | How often user pays |
| `contract_duration_type` | TEXT | `'MONTHS'` | Contract duration type |
| `contract_duration_value` | INTEGER | `1` | Duration value (days/months/years) |
| `contract_end_date` | INTEGER | NULL | Specific end date (when type=SPECIFIC_DATE) |
| `icon` | TEXT | `''` | Icon resource name or emoji |
| `currency` | TEXT | `'CZK'` | ISO 4217 currency code |
| `last_prolongation_notified` | INTEGER | `0` | Last notification timestamp (ms) |
| `prolongation_dismissed_until` | INTEGER | `0` | Dismissal end timestamp (ms) |
| `reminders_enabled` | INTEGER | `1` | Whether reminders are enabled for this subscription |

### Table: `notification_history`

| Column | Type | Default | Description |
|--------|------|---------|-------------|
| `id` | INTEGER | AUTOINCREMENT | Primary key |
| `subscription_id` | INTEGER | — | Foreign key to subscriptions |
| `phase` | TEXT | — | Reminder phase (7_DAYS, 3_DAYS, FINAL) |
| `sent_at` | INTEGER | — | Timestamp when notification was sent (ms) |
| `acknowledged` | INTEGER | `0` | Whether user acknowledged the notification |
| `user_action` | TEXT | NULL | Action taken (prolong, snooze, dismiss) |
| `snooze_until` | INTEGER | NULL | When snooze expires (ms) |
| `action_details` | TEXT | NULL | Additional context (e.g., "prolonged by 1 month") |
| `dismiss_duration` | INTEGER | NULL | Days of dismissal (for DISMISS_7D etc.) |
| `channel_id` | TEXT | NULL | Which notification channel was used |

**Foreign Key**: `subscription_id` references `subscriptions(id)` with `ON DELETE CASCADE`

### Enums (stored as TEXT)

**PaymentFrequency**: `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`

**ContractDurationType**: `DAYS`, `MONTHS`, `YEARS`, `SPECIFIC_DATE`, `INDEFINITE`

**ReminderType**: `ONE_WEEK`, `TWO_WEEKS`, `THIRTY_DAYS`, `SIXTY_DAYS`, `CUSTOM`

## ViewModel API

### State Flows

```kotlin
// All subscriptions (reactive)
val subscriptions: Flow<List<Subscription>>

// Total annual cost across all currencies (reference only)
val totalAnnualCost: Flow<Double>

// Annual cost grouped by currency code
val currencyGroupedTotals: Flow<Map<String, Double>>

// Number of distinct active currencies
val activeCurrencyCount: Flow<Int>

// Public flow for background workers
val subscriptionsFlow: Flow<List<Subscription>>
```

### Methods

```kotlin
// Insert a new subscription. Returns the generated ID.
suspend fun insert(subscription: Subscription): Long

// Update an existing subscription
suspend fun update(subscription: Subscription)

// Delete a subscription
suspend fun delete(subscription: Subscription)

// Get a subscription by ID (used by NotificationActionReceiver)
suspend fun getSubscriptionById(id: Long): Subscription?

// Get all subscriptions approaching prolongation
suspend fun getUpcomingProlongations(): List<Subscription>

// Get days until contract expiry for a specific subscription
suspend fun getDaysUntilContractExpiry(subscription: Subscription): Int
```

## Entity Extension Functions

### Calculation Functions

| Function | Returns | Description |
|----------|---------|-------------|
| `getAnnualCost()` | `Double` | `paymentAmount × paymentsPerYear` based on frequency |
| `getContractExpirationDate()` | `Long` | Expiry timestamp based on duration type |
| `calculatePaymentsInContract()` | `Int` | Number of payments within contract period |
| `getNextPaymentDate()` | `Long` | Next payment date after startDate |
| `daysUntilNextPayment()` | `Int` | Days until next payment from now |
| `daysUntilContractExpiry()` | `Int` | Days until contract expires from now |

### Notification Functions

| Function | Returns | Description |
|----------|---------|-------------|
| `isWithinCancellationWindow()` | `Boolean` | True if within reminder window before expiry |
| `shouldShowProlongationNotification()` | `Boolean` | True if a notification should fire (not dismissed, not notified today) |

### Mutator Functions (return updated copies)

| Function | Returns | Description |
|----------|---------|-------------|
| `markAsNotified()` | `Subscription` | Sets `lastProlongationNotified = System.currentTimeMillis()` |
| `dismissUntilTomorrowNoon()` | `Subscription` | Sets `prolongationDismissedUntil` to tomorrow noon |
| `clearDismissal()` | `Subscription` | Resets `prolongationDismissedUntil = 0` |

### Helper Functions

| Function | Returns | Description |
|----------|---------|-------------|
| `formatNextPaymentDate()` | `String` | Formatted next payment date (Czech locale) |
| `formatContractExpiryDate()` | `String` | Formatted contract expiry date (Czech locale) |
| `currencySymbol()` | `String` | Human-readable currency symbol (e.g., "Kč" for CZK) |
| `getDayStart(timestamp)` | `Long` | Midnight timestamp for the given day |

### List Extension

| Function | Returns | Description |
|----------|---------|-------------|
| `List<Subscription>.getAlertSubscriptions()` | `List<Subscription>` | Subscriptions that should appear in the alert card |

## Predefined Services

```kotlin
sealed class PredefinedService(val name: String, val iconResourceName: String) {
    // Streaming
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

## Reminder Configuration

### ReminderConfig Data Class

| Field | Type | Default | Description |
|-------|------|---------|-------------|
| `enabled` | Boolean | `true` | Master toggle for reminders |
| `soundEnabled` | Boolean | `true` | Whether to play sound on notification |
| `vibrationEnabled` | Boolean | `true` | Whether to vibrate on notification |

### ReminderPhaseDef Data Class

| Field | Type | Description |
|-------|------|-------------|
| `daysBeforeExpiry` | Int | Days before contract expiry when this phase triggers |
| `label` | String | Human-readable label for the phase |
| `channelId` | String | Notification channel ID for this phase |

### ReminderNotificationChannels Object

| Constant | Value | Description |
|---------|-------|-------------|
| `GENERAL` | `"reminder_general"` | General reminder channel |
| `GENERAL_NAME` | "Připomínky k předplatným" | Czech name for general channel |
| `GENERAL_DESC` | "Běžné připomínky před vypršením" | Description |
| `URGENT` | `"reminder_urgent"` | Urgent reminder channel |
| `URGENT_NAME` | "Naléhavé připomínky" | Czech name for urgent channel |
| `URGENT_DESC` | "Naléhavé připomínky (7 a 3 dny)" | Description |
| `FINAL` | `"reminder_final"` | Final reminder channel |
| `FINAL_NAME` | "Poslední šance" | Czech name for final channel |
| `FINAL_DESC` | "Kritické připomínky — vypršení dnes nebo brzy" | Description |

## Notification System API

### Channels

| Channel ID | Name | Importance | Used When |
|-----------|------|------------|-----------|
| `prolongation_reminder` | "Reminder of subscription prolongation" | DEFAULT | Contract ending in 7-60 days |
| `urgent_prolongation` | "Urgent reminders" | HIGH | Contract ending within 3 days |

### Action Broadcasts

| Action Pattern | Intent Extra | Effect |
|---------------|--------------|--------|
| `PROLONGATE_{id}` | `SUBSCRIPTION_ID` (Long) | Mark as notified + clear dismissal |
| `SNOOZE_{id}` | `SUBSCRIPTION_ID` (Long) | Dismiss until tomorrow noon |

### MainActivity Intent Extra

| Key | Type | Purpose |
|-----|------|---------|
| `EDIT_SUBSCRIPTION_ID` | Long | Opens MainActivity and scrolls to/edit the specified subscription |

## Dependency Versions

| Library | Version |
|---------|---------|
| Android Core KTX | 1.15.0 |
| AppCompat | 1.7.0 |
| Material | 1.12.0 |
| Compose BOM | 2024.10.00 |
| Compose UI | 1.7.8 |
| Material 3 | 1.3.1 |
| Room | 2.6.1 |
| Lifecycle (Compose) | 2.8.6 |
| WorkManager | 2.10.0 |
| Activity Compose | 1.9.2 |

## Testing Stack

| Library | Version | Purpose |
|---------|---------|---------|
| JUnit 4 | 4.13.2 | Unit testing framework |
| Room Testing | 2.6.1 | In-memory database for DAO tests |
| Kotlinx Coroutines Test | 1.8.1 | Test协outines dispatchers |
| Turbine | 1.1.0 | Flow testing assertions |
| Compose UI Test | (BOM) | UI component testing |
