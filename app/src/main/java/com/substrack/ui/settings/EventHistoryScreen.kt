package com.substrack.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.substrack.R
import com.substrack.data.SubscriptionEvent
import com.substrack.data.SubscriptionEventType
import android.widget.Toast
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatTimestamp(ts: Long): String =
    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ts))

/** Filter selection for the event history screen. */
private enum class EventFilter { ALL, REMINDERS, SUBSCRIPTIONS }

/**
 * Unified event history screen ("Historie událostí").
 * Shows every recorded subscription event (newest first) with the service
 * name snapshot, event type, timestamp and optional details.
 */
@Composable
fun EventHistoryScreen(
    onBack: () -> Unit,
    viewModel: SubscriptionViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val events by viewModel.allEvents.collectAsState(initial = emptyList())
    var selectedFilter by remember { mutableStateOf(EventFilter.ALL) }
    var showClearDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // System Back closes this screen instead of exiting the app.
    BackHandler(enabled = true) { onBack() }

    val filtered = remember(events, selectedFilter) {
        when (selectedFilter) {
            EventFilter.ALL -> events.filter { it.eventType != SubscriptionEventType.REMINDER_CONFIG }
            EventFilter.REMINDERS -> events.filter {
                it.eventType == SubscriptionEventType.REMINDER_SENT ||
                    it.eventType == SubscriptionEventType.REMINDER_ACTION ||
                    it.eventType == SubscriptionEventType.REMINDER_CONFIG
            }
            EventFilter.SUBSCRIPTIONS -> events.filter {
                it.eventType == SubscriptionEventType.CREATED ||
                    it.eventType == SubscriptionEventType.EDITED ||
                    it.eventType == SubscriptionEventType.SUSPENDED ||
                    it.eventType == SubscriptionEventType.RESUMED ||
                    it.eventType == SubscriptionEventType.TERMINATED ||
                    it.eventType == SubscriptionEventType.RESTORED ||
                    it.eventType == SubscriptionEventType.DELETED
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Section header with back arrow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.event_history_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showClearDialog = true }) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.event_history_clear),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedFilter == EventFilter.ALL,
                onClick = { selectedFilter = EventFilter.ALL },
                label = { Text(stringResource(R.string.event_filter_all)) }
            )
            FilterChip(
                selected = selectedFilter == EventFilter.REMINDERS,
                onClick = { selectedFilter = EventFilter.REMINDERS },
                label = { Text(stringResource(R.string.event_filter_reminders)) }
            )
            FilterChip(
                selected = selectedFilter == EventFilter.SUBSCRIPTIONS,
                onClick = { selectedFilter = EventFilter.SUBSCRIPTIONS },
                label = { Text(stringResource(R.string.event_filter_subscriptions)) }
            )
        }

        if (filtered.isEmpty()) {
            EmptyHistory(modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = filtered,
                    key = { it.id }
                ) { event ->
                    EventItemCard(
                        event = event,
                        // String resolved in callback; recomposition-sensitivity not applicable.
                        serviceName = event.subscriptionName.ifBlank {
                            @Suppress("LocalContextGetResourceValueCall")
                            context.getString(R.string.history_unknown_service)
                        }
                    )
                }
            }
        }
    }

    // Destructive — warning tone, confirmed before wiping the audit trail.
    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(stringResource(R.string.event_history_clear_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    scope.launch {
                        viewModel.clearEventHistory()
                        Toast.makeText(
                            context,
                            // String resolved in callback; recomposition-sensitivity not applicable.
                            @Suppress("LocalContextGetResourceValueCall")
                            context.getString(R.string.event_history_cleared),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) {
                    Text(stringResource(R.string.yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun EmptyHistory(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.NotificationsActive,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(56.dp)
        )

        Text(
            text = stringResource(R.string.event_history_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp, start = 32.dp, end = 32.dp)
        )
    }
}

@Composable
private fun EventItemCard(
    event: SubscriptionEvent,
    serviceName: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = serviceName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = eventIcon(event.eventType),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = eventTypeLabel(event.eventType),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = formatTimestamp(event.timestamp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!event.details.isNullOrBlank()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Text(
                    text = event.details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Localized label for a subscription event type. */
@Composable
private fun eventTypeLabel(type: SubscriptionEventType): String {
    val resId = when (type) {
        SubscriptionEventType.CREATED -> R.string.event_type_created
        SubscriptionEventType.EDITED -> R.string.event_type_edited
        SubscriptionEventType.SUSPENDED -> R.string.event_type_suspended
        SubscriptionEventType.RESUMED -> R.string.event_type_resumed
        SubscriptionEventType.TERMINATED -> R.string.event_type_terminated
        SubscriptionEventType.RESTORED -> R.string.event_type_restored
        SubscriptionEventType.DELETED -> R.string.event_type_deleted
        SubscriptionEventType.REMINDER_SENT -> R.string.event_type_reminder_sent
        SubscriptionEventType.REMINDER_ACTION -> R.string.event_type_reminder_action
        SubscriptionEventType.REMINDER_CONFIG -> R.string.event_type_reminder_config
    }
    return stringResource(resId)
}

/** Icon for a subscription event type. */
private fun eventIcon(type: SubscriptionEventType): ImageVector = when (type) {
    SubscriptionEventType.CREATED -> Icons.Default.Add
    SubscriptionEventType.EDITED -> Icons.Default.Edit
    SubscriptionEventType.SUSPENDED -> Icons.Default.Pause
    SubscriptionEventType.RESUMED -> Icons.Default.PlayArrow
    SubscriptionEventType.TERMINATED -> Icons.Default.Cancel
    SubscriptionEventType.RESTORED -> Icons.Default.History
    SubscriptionEventType.DELETED -> Icons.Default.Delete
    SubscriptionEventType.REMINDER_SENT -> Icons.Default.Notifications
    SubscriptionEventType.REMINDER_ACTION -> Icons.Default.TouchApp
    SubscriptionEventType.REMINDER_CONFIG -> Icons.Default.NotificationsActive
}