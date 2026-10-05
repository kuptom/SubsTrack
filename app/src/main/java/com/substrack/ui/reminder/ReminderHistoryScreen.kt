package com.substrack.ui.reminder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsPaused
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.substrack.data.NotificationAction
import com.substrack.data.NotificationHistory
import com.substrack.data.ReminderPhase
import com.substrack.data.Subscription
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Screen showing notification history across all subscriptions.
 */
@Composable
fun ReminderHistoryScreen(
    history: List<NotificationHistory>,
    subscriptions: Map<Long, Subscription>,
    onBack: () -> Unit,
    onClearHistory: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var selectedSubId: Long? by remember { mutableStateOf(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Historie připomínek") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Zpět")
                    }
                },
                actions = {
                    IconButton(onClick = { 
                        showClearDialog = true
                        selectedSubId = null
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = "Smazat historii")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        },
        modifier = modifier.fillMaxSize()
    ) { padding ->
        if (history.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.NotificationsPaused,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                )
                Spacer(modifier = Modifier.size(16.dp))
                Text(
                    "Žádná historie připomínek",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    "Zde se zobrazí historie zaslaných připomínek.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(history, key = { it.id }) { entry ->
                    NotificationHistoryItem(
                        historyEntry = entry,
                        subscription = subscriptions[entry.subscriptionId],
                        onDelete = {
                            selectedSubId = entry.subscriptionId
                            onClearHistory(selectedSubId)
                        }
                    )
                }
            }
        }
    }

    // Clear history confirmation dialog
    if (showClearDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Smazat historii") },
            text = { Text("Opravdu chcete smazat historii připomínek?") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    onClearHistory(selectedSubId)
                    showClearDialog = false
                }) {
                    Text("Smazat", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showClearDialog = false }) {
                    Text("Zrušit")
                }
            }
        )
    }
}

@Composable
fun NotificationHistoryItem(
    historyEntry: NotificationHistory,
    subscription: Subscription?,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("cs", "CZ"))
    val sentDate = dateFormat.format(Date(historyEntry.sentAt))
    
    val (icon, iconColor, actionText) = getActionDisplay(historyEntry)
    
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = iconColor
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Column {
                        Text(
                            text = subscription?.name ?: "Neznámé předplatné",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Zasláno: $sentDate",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Smazat",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            Divider(modifier = Modifier.padding(top = 8.dp))
            
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Fáze: ${getPhaseLabel(historyEntry.phase)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.size(16.dp))
                if (historyEntry.userAction != null) {
                    Text(
                        text = "Akce: $actionText",
                        style = MaterialTheme.typography.bodySmall,
                        color = iconColor
                    )
                }
                if (historyEntry.dismissDuration != null) {
                    Spacer(modifier = Modifier.size(16.dp))
                    Text(
                        text = "Odloženo na ${historyEntry.dismissDuration} dní",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun getActionDisplay(entry: NotificationHistory): Pair<androidx.compose.ui.graphics.vector.ImageVector, Color, String> {
    return when (entry.userAction) {
        NotificationAction.NONE -> Pair(
            Icons.Default.Info,
            MaterialTheme.colorScheme.primary,
            "Zobrazeno"
        )
        NotificationAction.SNOOZE -> Pair(
            Icons.Default.Schedule,
            MaterialTheme.colorScheme.tertiary,
            "Odloženo"
        )
        NotificationAction.PROLONGATE -> Pair(
            Icons.Default.NotificationsActive,
            MaterialTheme.colorScheme.tertiary,
            "Prodlouženo"
        )
        NotificationAction.TERMINATE -> Pair(
            Icons.Default.NotificationsPaused,
            MaterialTheme.colorScheme.error,
            "Zrušeno"
        )
        NotificationAction.DISMISS -> Pair(
            Icons.Default.NotificationsPaused,
            MaterialTheme.colorScheme.secondary,
            "Připomínky odloženy"
        )
        null -> Pair(
            Icons.Default.Notifications,
            MaterialTheme.colorScheme.onSurfaceVariant,
            ""
        )
    }
}

private fun getPhaseLabel(phase: ReminderPhase): String {
    return when (phase) {
        ReminderPhase.WARN_30 -> "Varování (30+ dní)"
        ReminderPhase.WARN_14 -> "Upozornění (14 dní)"
        ReminderPhase.URGENT -> "Naléhavé (7 dní)"
        ReminderPhase.CRITICAL -> "Kritické (3 dny)"
        ReminderPhase.FINAL -> "Poslední šance"
    }
}
