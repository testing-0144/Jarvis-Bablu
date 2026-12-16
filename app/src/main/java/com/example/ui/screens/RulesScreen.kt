package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PhoneDisabled
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AssistantPreferences
import com.example.data.local.LocationRuleEntity
import com.example.model.LocationMode
import com.example.model.SpeakerRole
import com.example.ui.components.StitchMenuAction
import com.example.ui.components.StitchOverflowMenu
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesScreen(
    prefs: AssistantPreferences,
    rules: List<LocationRuleEntity>,
    geofenceStatus: String,
    hasLocationPermission: Boolean,
    isCallScreeningEnabled: Boolean,
    isNotificationListenerEnabled: Boolean,
    onUpsertRule: (LocationRuleEntity) -> Unit,
    onApplyRuleNow: (LocationRuleEntity) -> Unit,
    onDeleteRule: (String) -> Unit = {},
    onDuplicateRule: (LocationRuleEntity) -> Unit = {},
    onSetLocationMode: (LocationMode) -> Unit,
    onSyncGeofences: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit
) {
    val ext = LocalBabluColors.current
    val isOwner = prefs.speakerRole == SpeakerRole.OWNER
    var showAddDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<LocationRuleEntity?>(null) }

    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            onSyncGeofences()
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Stitch Geofence Radar Hero Header
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, ext.divider),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(136.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_rules_map_1797357257769),
                            contentDescription = "Geofence Radar Map",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xFF0B1220).copy(alpha = 0.55f),
                                            Color(0xFF0B1220).copy(alpha = 0.92f)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "MODE: ${prefs.locationMode.label.uppercase()} • $geofenceStatus",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = ext.goldAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                StitchOverflowMenu(
                                    contentDescription = "Rules menu",
                                    testTag = "rules_more_menu",
                                    tint = Color(0xFFE6EDF7),
                                    actions = listOf(
                                        StitchMenuAction("Add New Rule", Icons.Rounded.Add, onClick = { if (isOwner) showAddDialog = true }),
                                        StitchMenuAction("Sync Geofences Now", Icons.Rounded.MyLocation, onClick = onSyncGeofences),
                                        StitchMenuAction("Call Screening Role", Icons.Outlined.PhoneDisabled, onClick = onRequestCallScreeningRole),
                                        StitchMenuAction("Notification Access", Icons.Outlined.NotificationsOff, onClick = onOpenNotificationListenerSettings)
                                    )
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Geofence & Mode Rules",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color(0xFFE6EDF7)
                                )
                                Text(
                                    text = if (isOwner) {
                                        "Auto DND, CallScreening SMS & Notification silence by place."
                                    } else {
                                        "View-only (${prefs.speakerRole.label}). Only Owner can modify rules."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF93A4BF)
                                )
                            }
                        }
                    }
                }
            }

            // Phase 2 Automation Readiness Banner
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, ext.divider),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Automation Services", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = geofenceStatus,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = {
                                    if (hasLocationPermission) {
                                        onSyncGeofences()
                                    } else {
                                        locationPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                label = { Text(if (hasLocationPermission) "Sync Geofences" else "Enable Location") },
                                modifier = Modifier.testTag("sync_geofences_chip")
                            )

                            AssistChip(
                                onClick = onRequestCallScreeningRole,
                                leadingIcon = {
                                    Icon(Icons.Outlined.PhoneDisabled, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                label = {
                                    Text(if (isCallScreeningEnabled) "Call Screen: ON" else "Enable Call Screen")
                                },
                                modifier = Modifier.testTag("enable_call_screening_chip")
                            )

                            AssistChip(
                                onClick = onOpenNotificationListenerSettings,
                                leadingIcon = {
                                    Icon(Icons.Outlined.NotificationsOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                label = {
                                    Text(if (isNotificationListenerEnabled) "Notif Access: ON" else "Enable Notif Silence")
                                },
                                modifier = Modifier.testTag("enable_notif_listener_chip")
                            )
                        }
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LocationMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.locationMode == mode,
                            onClick = { if (isOwner) onSetLocationMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            items(rules, key = { it.id }) { rule ->
                val isMasjid = rule.modeKey == "masjid"
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = if (rule.isActive) {
                        BorderStroke(1.5.dp, if (isMasjid) ext.goldAccent else MaterialTheme.colorScheme.primary)
                    } else {
                        BorderStroke(1.dp, ext.divider)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rule_card_${rule.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                when (rule.modeKey) {
                                    "masjid" -> Image(
                                        painter = painterResource(id = R.drawable.img_masjid_crescent_1797357261437),
                                        contentDescription = "Masjid Crescent",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    "home" -> Icon(Icons.Outlined.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    "office" -> Icon(Icons.Outlined.WorkOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    else -> Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                                Column {
                                    Text(
                                        text = rule.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "${String.format("%.4f", rule.latitude)}, ${String.format("%.4f", rule.longitude)} • ${rule.radiusMeters}m • ${rule.timeWindow}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = rule.isActive,
                                    enabled = isOwner,
                                    onCheckedChange = { checked ->
                                        onUpsertRule(rule.copy(isActive = checked))
                                    },
                                    modifier = Modifier.testTag("rule_toggle_${rule.id}")
                                )
                                if (isOwner) {
                                    StitchOverflowMenu(
                                        contentDescription = "Rule actions for ${rule.name}",
                                        testTag = "rule_more_${rule.id}",
                                        actions = listOf(
                                            StitchMenuAction("Apply Rule Now", Icons.Outlined.PlayArrow, onClick = { onApplyRuleNow(rule) }),
                                            StitchMenuAction("Edit Place & Radius", Icons.Outlined.Edit, onClick = { editingRule = rule }),
                                            StitchMenuAction("Duplicate Rule", Icons.Outlined.ContentCopy, onClick = { onDuplicateRule(rule) }),
                                            StitchMenuAction("Delete Rule", Icons.Outlined.DeleteOutline, isDestructive = true, onClick = { onDeleteRule(rule.id) })
                                        )
                                    )
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = { if (isOwner) onUpsertRule(rule.copy(dndOn = !rule.dndOn)) },
                                label = { Text(if (rule.dndOn) "DND: ON" else "DND: OFF") }
                            )
                            AssistChip(
                                onClick = { if (isOwner) onUpsertRule(rule.copy(rejectCallsAutoReply = !rule.rejectCallsAutoReply)) },
                                label = { Text(if (rule.rejectCallsAutoReply) "Auto-reply Calls" else "Allow Calls") }
                            )
                            AssistChip(
                                onClick = { if (isOwner) onUpsertRule(rule.copy(silenceNotifications = !rule.silenceNotifications)) },
                                label = { Text(if (rule.silenceNotifications) "Silence Notifs" else "Normal Notifs") }
                            )
                            AssistChip(
                                onClick = { if (isOwner) editingRule = rule },
                                label = { Text("Vol ${rule.volumePercent}%") }
                            )
                        }

                        if (isMasjid || rule.rejectCallsAutoReply) {
                            Text(
                                text = "Auto-SMS: \"Abhi ${prefs.ownerName} busy hain / namaz padh rahe hain. Baad mein baat karenge.\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.goldAccent
                            )
                        }

                        if (isOwner) {
                            OutlinedButton(
                                onClick = { onApplyRuleNow(rule) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("apply_rule_${rule.id}")
                            ) {
                                Text("Apply ${rule.name} Rule Now")
                            }
                        }
                    }
                }
            }
        }

        if (isOwner) {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("add_rule_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add custom rule")
            }
        }
    }

    if (showAddDialog || editingRule != null) {
        val target = editingRule
        var name by remember(target) { mutableStateOf(target?.name ?: "") }
        var latText by remember(target) { mutableStateOf(target?.latitude?.toString() ?: "19.0760") }
        var lngText by remember(target) { mutableStateOf(target?.longitude?.toString() ?: "72.8777") }
        var radius by remember(target) { mutableStateOf(target?.radiusMeters?.toString() ?: "120") }
        var volText by remember(target) { mutableStateOf(target?.volumePercent?.toString() ?: "40") }
        var timeWindow by remember(target) { mutableStateOf(target?.timeWindow ?: "08:00 - 22:00") }

        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                editingRule = null
            },
            title = { Text(if (target == null) "Add Custom Geofence Rule" else "Edit Rule: ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Place Name") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { latText = it },
                            label = { Text("Latitude") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lngText,
                            onValueChange = { lngText = it },
                            label = { Text("Longitude") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = radius,
                            onValueChange = { radius = it.filter { c -> c.isDigit() } },
                            label = { Text("Radius (m)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = volText,
                            onValueChange = { volText = it.filter { c -> c.isDigit() } },
                            label = { Text("Volume %") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = timeWindow,
                        onValueChange = { timeWindow = it },
                        label = { Text("Time Window") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            onUpsertRule(
                                LocationRuleEntity(
                                    id = target?.id ?: "custom_${UUID.randomUUID().toString().take(6)}",
                                    name = name.trim(),
                                    modeKey = target?.modeKey ?: "custom",
                                    latitude = latText.toDoubleOrNull() ?: (target?.latitude ?: 19.0760),
                                    longitude = lngText.toDoubleOrNull() ?: (target?.longitude ?: 72.8777),
                                    radiusMeters = radius.toIntOrNull()?.coerceIn(30, 5000) ?: 120,
                                    timeWindow = timeWindow.ifBlank { "All day" },
                                    dndOn = target?.dndOn ?: false,
                                    rejectCallsAutoReply = target?.rejectCallsAutoReply ?: false,
                                    silenceNotifications = target?.silenceNotifications ?: true,
                                    volumePercent = (volText.toIntOrNull() ?: 40).coerceIn(0, 100),
                                    isActive = target?.isActive ?: true
                                )
                            )
                        }
                        showAddDialog = false
                        editingRule = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddDialog = false
                        editingRule = null
                    }
                ) { Text("Cancel") }
            }
        )
    }
}
