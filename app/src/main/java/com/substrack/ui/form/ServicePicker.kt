package com.substrack.ui.form

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.R
import com.substrack.data.PredefinedService
import com.substrack.ui.theme.resolveIconResId

// ──── Enhanced Service Selector with Inline Editing ─────────────────────────────

/**
 * Enhanced service selector that combines:
 * - Predefined service selection from scrollable list
 * - Inline custom service name editing
 * - Icon picker with emoji selection and custom icon input
 */
@Composable
fun EnhancedServiceSelector(
    initialIcon: String = "",
    initialName: String = "",
    onSelectionChanged: (icon: String, name: String) -> Unit
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var currentIcon by rememberSaveable { mutableStateOf(initialIcon) }
    var currentName by rememberSaveable { mutableStateOf(initialName) }

    // Sync with parent when initial values change
    LaunchedEffect(initialIcon, initialName) {
        currentIcon = initialIcon
        currentName = initialName
    }

    fun update(icon: String, name: String) {
        currentIcon = icon
        currentName = name
        onSelectionChanged(icon, name)
    }

    if (showPicker) {
        UnifiedServiceIconPicker(
            initialIcon = currentIcon,
            initialName = currentName,
            onDismiss = { showPicker = false },
            onApply = { icon, name ->
                update(icon, name)
            }
        )
    }

    // Single clickable card showing current state
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showPicker = true },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp)
        ) {
            // Large icon
            val iconContext = LocalContext.current
            val resolvedIconResId = if (currentIcon.isNotBlank()) iconContext.resolveIconResId(currentIcon) else 0
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (resolvedIconResId != 0) {
                    Image(
                        painter = painterResource(resolvedIconResId),
                        // No tint: brand logos (Hulu, Netflix, …) must keep their
                        // original colors; tinting them renders a solid square.
                        contentDescription = null,
                        modifier = Modifier.size(32.dp)
                    )
                } else {
                    Text(
                        text = currentIcon.ifBlank { "📌" },
                        fontSize = 26.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            // Name only (label provided by parent)
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = currentName.ifBlank { stringResource(R.string.service_selected_placeholder) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (currentName.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    fontWeight = if (currentName.isNotBlank()) FontWeight.Medium else FontWeight.Normal
                )
            }

            // Chevron
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = stringResource(R.string.open_picker),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedServiceIconPicker(
    initialIcon: String,
    initialName: String,
    onDismiss: () -> Unit,
    onApply: (icon: String, name: String) -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // Selection is stored by service identity (name), never by index into the
    // filtered list — the index would point at a different service after a search change.
    var selectedServiceName by rememberSaveable { mutableStateOf<String?>(null) }
    var customName by rememberSaveable { mutableStateOf(initialName) }
    var customEmoji by rememberSaveable { mutableStateOf(initialIcon) }
    var showEmojiSheet by rememberSaveable { mutableStateOf(false) }

    // Resolve the selected service from the full (unfiltered) list by identity
    val selectedService = remember(selectedServiceName) {
        selectedServiceName?.let { sel -> PredefinedService.all.firstOrNull { it.name == sel } }
    }

    val filteredServices = remember(searchQuery) {
        val query = searchQuery.lowercase()
        PredefinedService.all.filter { service ->
            service.name.lowercase().contains(query) ||
                    service.iconResourceName.lowercase().contains(query)
        }
    }

    val trimmedCustomName = customName.trim()
    // Custom input takes priority over a grid selection; fall back to the grid selection.
    val useCustom = trimmedCustomName.isNotBlank()
    val applyEnabled = useCustom || selectedService != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.service_and_icon)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Search
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(stringResource(R.string.search_hint)) },
                    placeholder = { Text(stringResource(R.string.search_placeholder)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, stringResource(R.string.clear_search))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // 2. Predefined services grid — tap highlights, does not apply
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.heightIn(max = 300.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(filteredServices.size, { i -> filteredServices[i].name }) { index ->
                        val service = filteredServices[index]
                        val isSelected = service.name == selectedServiceName

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedServiceName = service.name },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    MaterialTheme.colorScheme.surface
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                val context = LocalContext.current
                                val iconResId = context.resolveIconResId(service.iconResourceName)
                                if (iconResId != 0) {
                                    Image(
                                        painter = painterResource(iconResId),
                                        contentDescription = null,
                                        modifier = Modifier.size(32.dp)
                                    )
                                } else if (service.iconResourceName.isNotBlank()) {
                                    Text(
                                        text = service.iconResourceName,
                                        fontSize = 28.sp
                                    )
                                }
                                Text(
                                    text = if (service === PredefinedService.Other) stringResource(R.string.service_other) else service.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected)
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    else
                                        MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    thickness = 1.dp,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                // 3. Custom service row — always visible
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text(stringResource(R.string.custom_service)) },
                        placeholder = { Text(stringResource(R.string.custom_service_name_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showEmojiSheet = true }) {
                        Text(
                            text = customEmoji.ifBlank { "📌" },
                            fontSize = 22.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (useCustom) {
                        onApply(customEmoji.ifBlank { "📌" }, trimmedCustomName)
                    } else if (selectedService != null) {
                        onApply(selectedService.iconResourceName, selectedService.name)
                    }
                    onDismiss()
                },
                enabled = applyEnabled
            ) {
                Text(stringResource(R.string.apply_service))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )

    // Emoji picker bottom sheet
    if (showEmojiSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEmojiSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.custom_emoji),
                    style = MaterialTheme.typography.titleMedium
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(8),
                    modifier = Modifier.heightIn(max = 320.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(commonIconList.size) { index ->
                        val emoji = commonIconList[index]
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clickable {
                                    customEmoji = emoji
                                    showEmojiSheet = false
                                }
                                .background(
                                    if (emoji == customEmoji)
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                    else
                                        Color.Transparent,
                                    CircleShape
                                )
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = emoji, fontSize = 22.sp)
                        }
                    }
                }
            }
        }
    }
}

// Shared emoji list used by the emoji picker bottom sheet
private val commonIconList = listOf(
    "🎵", "🎶", "🎧", "🎤", "🎹", "🎺", "🎸", "🥁",
    "📺", "🎬", "🎭", "🎪", "🎮", "🕹️", "🎯", "🎳",
    "☁️", "💾", "💿", "📀", "💻", "🖥️", "⌨️", "🖱️", "📱", "📲",
    "💳", "💰", "💵", "💶", "💷", "🏦", "💼",
    "✈️", "🚀", "🚂", "🚢", "🚲", "🏨",
    "🍕", "🍔", "🍟", "🌮", "🍣", "🛵",
    "📚", "📖", "🎨",
    "⚽", "🏀", "🏋️", "💪",
    "👾", "🎲", "♟️",
    "🔴", "🟢", "🟡", "🟠", "🟣", "🔵", "⚫", "⚪", "🟤", "🟥", "🟧", "🟨", "🟩", "🟦", "🟪",
    "⭐", "🌟", "✨", "💫", "💥", "🔥", "💯", "💎", "🏆",
    "🌊", "🌈", "⚡", "❄️", "☀️", "🌙", "🌸", "🌺", "🌻"
)
