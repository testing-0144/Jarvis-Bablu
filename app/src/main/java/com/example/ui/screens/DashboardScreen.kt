package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AssistantPreferences
import com.example.data.local.AuditLogEntity
import com.example.data.local.FamilyMemberEntity
import com.example.data.local.ModelTokenSummary
import com.example.data.local.ProviderTokenSummary
import com.example.data.local.ScheduledTaskEntity
import com.example.data.local.TokenUsageEntity
import com.example.ui.components.StitchGlassCard
import com.example.ui.components.StitchMenuAction
import com.example.ui.components.StitchOverflowMenu
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    prefs: AssistantPreferences,
    todayTokens: Long,
    monthlyTokens: Long,
    monthlyCostUsd: Double,
    providerBreakdown: List<ProviderTokenSummary>,
    modelBreakdown: List<ModelTokenSummary> = emptyList(),
    recentTokenUsage: List<TokenUsageEntity> = emptyList(),
    todayCommands: Int,
    todayCalls: Int,
    todayMessages: Int,
    familyMembers: List<FamilyMemberEntity>,
    auditLogs: List<AuditLogEntity>,
    scheduledTasks: List<ScheduledTaskEntity>,
    isMicServiceRunning: Boolean,
    isBatteryOptIgnored: Boolean,
    hasMicPermission: Boolean,
    geofenceStatus: String,
    isCallScreeningEnabled: Boolean,
    isNotificationListenerEnabled: Boolean,
    capturedNotifCount: Int,
    onUpdateBriefingSchedule: (enabled: Boolean, hour: Int, minute: Int) -> Unit,
    onRunBriefingNow: () -> Unit,
    onUpsertScheduledTask: (ScheduledTaskEntity) -> Unit,
    onDeleteScheduledTask: (Long) -> Unit,
    onTestActiveApi: () -> Unit = {},
    onExportReport: () -> Unit = {},
    onClearUsageAndAudit: () -> Unit = {},
    onOpenModelsSettings: () -> Unit = {}
) {
    val ext = LocalBabluColors.current
    val limit = prefs.monthlyTokenLimit.coerceAtLeast(1L)
    val usedRatio = (monthlyTokens.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
    val pct = ((monthlyTokens * 100L) / limit).toInt()
    val remaining = (limit - monthlyTokens).coerceAtLeast(0L)
    val estInr = monthlyCostUsd * 84.0
    var showAddTaskDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${prefs.assistantName} Analytics & Stats",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Real-time per-API token meter • Local audit",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StitchOverflowMenu(
                        contentDescription = "Dashboard options",
                        testTag = "dashboard_more_menu",
                        actions = listOf(
                            StitchMenuAction("Test Active API Live", Icons.Outlined.AutoAwesome, onClick = onTestActiveApi),
                            StitchMenuAction("Export Token & Cost Report", Icons.Outlined.Share, onClick = onExportReport),
                            StitchMenuAction("Configure API Keys & Models", Icons.Outlined.Key, onClick = onOpenModelsSettings),
                            StitchMenuAction("Reset Token Meter & Logs", Icons.Outlined.DeleteOutline, isDestructive = true, onClick = onClearUsageAndAudit)
                        )
                    )
                }
            }

            // Per-API & Per-Model Real-Time Token Analytics Card
            item {
                StitchGlassCard(
                    accentColor = ext.goldAccent,
                    highlightBorder = pct >= 70,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_token_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Toll, contentDescription = null, tint = ext.goldAccent)
                            Column {
                                Text("Real-Time API Token Meter", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Har API & model ka alag token + INR spend",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "$pct%",
                            fontFamily = JetBrainsMonoFontFamily,
                            color = if (pct >= 90) MaterialTheme.colorScheme.error else ext.goldAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    LinearProgressIndicator(
                        progress = { usedRatio },
                        color = when {
                            pct >= 100 -> MaterialTheme.colorScheme.error
                            pct >= 70 -> ext.goldAccent
                            else -> MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricMini("Today", formatCompactCount(todayTokens))
                        MetricMini("This Month", "${formatCompactCount(monthlyTokens)} / ${formatCompactCount(limit)}")
                        MetricMini("Remaining", formatCompactCount(remaining))
                        MetricMini("Est. Cost", "$${String.format("%.4f", monthlyCostUsd)} (₹${String.format("%.2f", estInr)})")
                    }

                    if (modelBreakdown.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Per-API & Model Usage (In / Out Tokens)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val maxMod = modelBreakdown.maxOf { it.totalTokens }.coerceAtLeast(1L)
                        val primaryColor = MaterialTheme.colorScheme.primary
                        val goldColor = ext.goldAccent
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant
                        modelBreakdown.forEachIndexed { idx, row ->
                            val ratio = row.totalTokens.toFloat() / maxMod.toFloat()
                            val rowInr = row.totalUsd * 84.0
                            Surface(
                                color = ext.surfaceRaised,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, ext.divider),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("api_usage_row_${row.provider}_${row.model}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${row.provider} • ${row.model}",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                            Text(
                                                text = "${row.callCount} calls • In ${formatCompactCount(row.inputTokens)} / Out ${formatCompactCount(row.outputTokens)}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "${formatCompactCount(row.totalTokens)} tok",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (idx == 0) goldColor else primaryColor
                                            )
                                            Text(
                                                text = "$${String.format("%.4f", row.totalUsd)} • ₹${String.format("%.2f", rowInr)}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                    ) {
                                        drawRoundRect(
                                            color = trackColor,
                                            size = size,
                                            cornerRadius = CornerRadius(8f, 8f)
                                        )
                                        drawRoundRect(
                                            color = if (idx == 0) goldColor else primaryColor,
                                            topLeft = Offset.Zero,
                                            size = Size(size.width * ratio.coerceIn(0.05f, 1f), size.height),
                                            cornerRadius = CornerRadius(8f, 8f)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (providerBreakdown.isNotEmpty()) {
                        providerBreakdown.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(row.provider, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "${formatCompactCount(row.totalTokens)} tok • $${String.format("%.4f", row.totalUsd)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Abhi tak koi online API call nahi hui hai. Koi bhi API key add karke chat ya 'Test Live' chalayein — har call ke tokens turant yahan dikhenge.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (recentTokenUsage.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text("Live API Call Ledger (Latest ${recentTokenUsage.take(6).size})", style = MaterialTheme.typography.labelLarge)
                        }
                        recentTokenUsage.take(6).forEach { entry ->
                            val tStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestamp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$tStr • ${entry.provider} (${entry.model})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${entry.inputTokens}+${entry.outputTokens}=${entry.inputTokens + entry.outputTokens} tok • ₹${String.format("%.2f", entry.estimatedUsd * 84.0)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Phase 3 Morning Briefing & Scheduled Tasks Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, ext.divider),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_briefing_card")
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = ext.goldAccent)
                                Column {
                                    Text("Morning Briefing & Tasks", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "WorkManager Daily @ ${String.format("%02d:%02d", prefs.briefingHour, prefs.briefingMinute)}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.goldAccent
                                    )
                                }
                            }
                            Switch(
                                checked = prefs.briefingEnabled,
                                onCheckedChange = { onUpdateBriefingSchedule(it, prefs.briefingHour, prefs.briefingMinute) }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = onRunBriefingNow,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_run_briefing_button")
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Run Briefing Now")
                            }
                            OutlinedButton(
                                onClick = { showAddTaskDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("dashboard_add_task_button")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Task")
                            }
                        }

                        scheduledTasks.forEach { task ->
                            Surface(
                                color = ext.surfaceRaised,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(task.title, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            text = "${String.format("%02d:%02d", task.hour, task.minute)} • ${task.commandText}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = task.enabled,
                                        onCheckedChange = { onUpsertScheduledTask(task.copy(enabled = it)) }
                                    )
                                    IconButton(onClick = { onDeleteScheduledTask(task.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete scheduled task")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Activity Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, ext.divider),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Today's Activity", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricMini("Commands", todayCommands.toString())
                            MetricMini("Calls Handled", todayCalls.toString())
                            MetricMini("Messages Sent", todayMessages.toString())
                        }
                    }
                }
            }

            // Family Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, ext.divider),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Family & Roles", style = MaterialTheme.typography.titleSmall)
                        }
                        familyMembers.forEach { member ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${member.name} (${member.relation})", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = member.roleKey.uppercase(),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (member.roleKey == "owner") ext.goldAccent else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // System Health Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, ext.divider),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("System Health", style = MaterialTheme.typography.titleSmall)
                        }
                        HealthRow("Mic Foreground Service", if (isMicServiceRunning) "Running" else "Standby (Hold-to-Talk ready)", isMicServiceRunning)
                        HealthRow("Microphone Permission", if (hasMicPermission) "Granted" else "Needs grant", hasMicPermission)
                        HealthRow("Battery Optimization", if (isBatteryOptIgnored) "Unrestricted" else "Check ColorOS Settings", isBatteryOptIgnored)
                        HealthRow("Geofencing", geofenceStatus, !geofenceStatus.contains("Needs", ignoreCase = true))
                        HealthRow("Call Screening (Auto-SMS)", if (isCallScreeningEnabled) "Active Role" else "Enable in Rules", isCallScreeningEnabled)
                        HealthRow("Notification Silence/Summary", if (isNotificationListenerEnabled) "Active ($capturedNotifCount buffered)" else "Enable in Rules", isNotificationListenerEnabled)
                        HealthRow("Kill Switch", if (prefs.killSwitchActive) "ACTIVE (Paused)" else "Ready", !prefs.killSwitchActive)
                    }
                }
            }

            // Recent Audit Log
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Text("Recent Local Audit Log", style = MaterialTheme.typography.titleSmall)
                }
            }

            if (auditLogs.isEmpty()) {
                item {
                    Text(
                        text = "No actions logged yet. Every call, SMS, rule change, and terminal command is recorded here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(auditLogs.take(12), key = { it.id }) { log ->
                    val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(log.timestamp))
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${log.action} -> ${log.target}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                                Text(
                                    text = "${log.details} • ${log.speakerName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = log.status.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (log.status == "success") ext.success else MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = timeStr,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTaskDialog) {
        var title by remember { mutableStateOf("") }
        var cmd by remember { mutableStateOf("") }
        var hourStr by remember { mutableStateOf("8") }
        var minStr by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showAddTaskDialog = false },
            title = { Text("Add Scheduled Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Task Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = cmd,
                        onValueChange = { cmd = it },
                        label = { Text("Reminder / Summary Note") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = hourStr,
                            onValueChange = { hourStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Hour (0-23)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minStr,
                            onValueChange = { minStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Minute") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (title.isNotBlank()) {
                            val h = (hourStr.toIntOrNull() ?: 8).coerceIn(0, 23)
                            val m = (minStr.toIntOrNull() ?: 0).coerceIn(0, 59)
                            onUpsertScheduledTask(
                                ScheduledTaskEntity(
                                    title = title.trim(),
                                    commandText = cmd.trim().ifBlank { "Scheduled reminder" },
                                    hour = h,
                                    minute = m,
                                    enabled = true
                                )
                            )
                        }
                        showAddTaskDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTaskDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MetricMini(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun HealthRow(label: String, status: String, healthy: Boolean) {
    val ext = LocalBabluColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = status,
            style = MaterialTheme.typography.labelLarge,
            color = if (healthy) ext.success else ext.warning
        )
    }
}
