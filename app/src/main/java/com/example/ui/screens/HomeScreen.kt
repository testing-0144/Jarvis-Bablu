package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AssistantPreferences
import com.example.model.OrbState
import com.example.ui.components.BabluOrb
import com.example.ui.components.StitchGlassCard
import com.example.ui.components.StitchMenuAction
import com.example.ui.components.StitchOverflowMenu
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors
import com.example.ui.theme.VoiceTranscriptStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    prefs: AssistantPreferences,
    orbState: OrbState,
    rmsLevel: Float,
    partialTranscript: String,
    lastReply: String,
    voiceError: String?,
    cloudVoiceError: String? = null,
    isGeminiLiveActive: Boolean = false,
    geminiLiveStatus: String? = null,
    isOnline: Boolean,
    hasActiveKey: Boolean,
    effectiveProviderLabel: String,
    monthlyTokensUsed: Long,
    activeApiTokensUsed: Long = 0L,
    activeApiCostUsd: Double = 0.0,
    onHoldTalkStart: () -> Unit,
    onHoldTalkStop: () -> Unit,
    onToggleGeminiLive: () -> Unit = {},
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleKillSwitch: () -> Unit,
    onCycleMode: () -> Unit,
    onRunBriefingNow: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenStudio: (Int) -> Unit = {},
    onTestActiveApi: () -> Unit = {},
    onSyncOtaNow: () -> Unit = {},
    onToggleDarkTheme: () -> Unit = {},
    onSpeakText: (String) -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    onCopyText: (String) -> Unit = {},
    onShareText: (String) -> Unit = {}
) {
    val ext = LocalBabluColors.current
    val tokensLeft = (prefs.monthlyTokenLimit - monthlyTokensUsed).coerceAtLeast(0L)
    val isListening = orbState == OrbState.LISTENING
    val isSpeaking = orbState == OrbState.SPEAKING
    val orbPrimaryColor = Color(prefs.orbColor.primaryHex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            orbPrimaryColor.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.width * 0.85f
                    )
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Stitch Header with 3-Dot Action Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = prefs.assistantName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Bolo. Ho jayega. • ${prefs.speakerName} (${prefs.speakerRole.label})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AssistChip(
                        onClick = onCycleMode,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = "Mode",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(prefs.activeMode.label) },
                        modifier = Modifier.testTag("home_mode_chip")
                    )

                    StitchOverflowMenu(
                        contentDescription = "Home quick options",
                        testTag = "home_more_menu",
                        actions = listOf(
                            StitchMenuAction("Test Active API Live", Icons.Outlined.AutoAwesome, onClick = onTestActiveApi),
                            StitchMenuAction("Sync Live Skills & Updates", Icons.Outlined.CloudSync, onClick = onSyncOtaNow),
                            StitchMenuAction("Run Morning Briefing", Icons.Outlined.Schedule, onClick = onRunBriefingNow),
                            StitchMenuAction("Open Token & Cost Stats", Icons.Outlined.Toll, onClick = onOpenDashboard),
                            StitchMenuAction("Toggle Dark / Light Theme", Icons.Outlined.Brightness6, onClick = onToggleDarkTheme),
                            StitchMenuAction("Open Jarvis Studio", Icons.Outlined.Terminal, onClick = { onOpenStudio(0) })
                        )
                    )
                }
            }

            // Stitch Live Status & Per-API Token Telemetry Pills
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val statusPulse = rememberInfiniteTransition(label = "home_status_pulse")
                val dotAlpha by statusPulse.animateFloat(
                    initialValue = 0.45f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                    label = "home_status_dot_alpha"
                )
                AssistChip(
                    onClick = {
                        if (isOnline && !hasActiveKey && !prefs.killSwitchActive) {
                            onOpenSettings()
                        } else {
                            onOpenChat()
                        }
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        prefs.killSwitchActive -> MaterialTheme.colorScheme.error
                                        isOnline && hasActiveKey -> ext.success.copy(alpha = dotAlpha)
                                        isOnline && !hasActiveKey -> ext.warning.copy(alpha = dotAlpha)
                                        else -> ext.warning
                                    }
                                )
                        )
                    },
                    label = {
                        Text(
                            when {
                                prefs.killSwitchActive -> "Paused"
                                isOnline && hasActiveKey -> "Online • $effectiveProviderLabel"
                                isOnline && !hasActiveKey -> "No API Key • Tap to Add"
                                else -> "Offline"
                            }
                        )
                    },
                    modifier = Modifier.testTag("status_online_chip")
                )

                AssistChip(
                    onClick = onOpenRules,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = "Location Mode",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(prefs.locationMode.label) },
                    modifier = Modifier.testTag("status_location_chip")
                )

                AssistChip(
                    onClick = onOpenDashboard,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Toll,
                            contentDescription = "API tokens used",
                            tint = ext.goldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        val tokenLabel = if (activeApiTokensUsed > 0L) {
                            "$effectiveProviderLabel ${formatCompactCount(activeApiTokensUsed)} • ₹${String.format("%.2f", activeApiCostUsd * 84.0)}"
                        } else {
                            "${formatCompactCount(tokensLeft)} left"
                        }
                        Text(
                            text = tokenLabel,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = ext.goldAccent
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(containerColor = ext.surfaceRaised),
                    modifier = Modifier.testTag("status_tokens_chip")
                )
            }

            // Central Orb
            BabluOrb(
                orbState = orbState,
                orbColor = prefs.orbColor,
                rmsLevel = rmsLevel,
                assistantName = prefs.assistantName,
                onClick = {
                    if (isListening) onHoldTalkStop() else onHoldTalkStart()
                },
                size = 216.dp,
                modifier = Modifier.testTag("home_orb")
            )

            // Live State Label
            val stateColor by animateColorAsState(
                targetValue = when {
                    prefs.killSwitchActive -> MaterialTheme.colorScheme.error
                    orbState == OrbState.THINKING -> ext.goldAccent
                    orbState == OrbState.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.primary
                },
                label = "home_orb_state_color"
            )
            AnimatedContent(
                targetState = if (prefs.killSwitchActive) "Automation paused (Kill Switch ON)" else orbState.label,
                label = "home_orb_state_text"
            ) { stateLabel ->
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = stateColor
                )
            }

            // Live Reply / Transcript Card with 3-Dot Menu
            val combinedVoiceErr = voiceError?.takeIf { it.isNotBlank() } ?: cloudVoiceError?.takeIf { it.isNotBlank() }
            AnimatedVisibility(visible = partialTranscript.isNotBlank() || lastReply.isNotBlank() || !combinedVoiceErr.isNullOrBlank()) {
                val cardText = when {
                    !voiceError.isNullOrBlank() -> voiceError
                    partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                    lastReply.isNotBlank() -> lastReply
                    else -> combinedVoiceErr.orEmpty()
                }
                StitchGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(spring()),
                    highlightBorder = isSpeaking || partialTranscript.isNotBlank(),
                    accentColor = if (!combinedVoiceErr.isNullOrBlank() && lastReply.isBlank() && partialTranscript.isBlank()) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                !voiceError.isNullOrBlank() -> "VOICE STATUS"
                                partialTranscript.isNotBlank() -> "LIVE TRANSCRIPT"
                                lastReply.isNotBlank() -> "LATEST RESPONSE • $effectiveProviderLabel"
                                else -> "CLOUD VOICE FALLBACK"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (voiceError.isNullOrBlank() && lastReply.isNotBlank()) {
                            StitchOverflowMenu(
                                contentDescription = "Reply options",
                                testTag = "home_reply_more_menu",
                                actions = listOf(
                                    StitchMenuAction("Speak Again (Neural Voice)", Icons.Outlined.VolumeUp, onClick = { onSpeakText(cardText) }),
                                    StitchMenuAction("Stop Voice", Icons.Rounded.Stop, onClick = onStopSpeaking),
                                    StitchMenuAction("Copy Text", Icons.Outlined.ContentCopy, onClick = { onCopyText(cardText) }),
                                    StitchMenuAction("Share Response", Icons.Outlined.Share, onClick = { onShareText(cardText) }),
                                    StitchMenuAction("Continue in Chat", Icons.Outlined.ChatBubbleOutline, onClick = onOpenChat)
                                )
                            )
                        }
                    }
                    Text(
                        text = cardText,
                        style = VoiceTranscriptStyle,
                        color = if (!voiceError.isNullOrBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!cloudVoiceError.isNullOrBlank() && lastReply.isNotBlank()) {
                        Text(
                            text = "Voice warning: $cloudVoiceError",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Hold-to-Talk Glowing Action Pill
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                contentColor = if (isListening) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .pointerInput(isListening) {
                        detectTapGestures(
                            onPress = {
                                onHoldTalkStart()
                                tryAwaitRelease()
                            },
                            onTap = {
                                if (isListening) onHoldTalkStop() else onHoldTalkStart()
                            }
                        )
                    }
                    .testTag("hold_to_talk_mic_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = "Hold to talk microphone",
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = when {
                            isListening -> "Listening... Tap to stop"
                            isSpeaking -> "Tap to interrupt & speak"
                            else -> "Hold or Tap to Talk"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            // Gemini Live Realtime Speech-to-Speech Button
            FilledTonalButton(
                onClick = onToggleGeminiLive,
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isGeminiLiveActive) MaterialTheme.colorScheme.errorContainer else ext.surfaceRaised,
                    contentColor = if (isGeminiLiveActive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("gemini_live_button")
            ) {
                Icon(
                    imageVector = if (isGeminiLiveActive) Icons.Rounded.Stop else Icons.Outlined.GraphicEq,
                    contentDescription = "Gemini Live speech to speech",
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isGeminiLiveActive) {
                        "Stop Gemini Live (${geminiLiveStatus ?: "Connected"})"
                    } else {
                        "Gemini Live Realtime Call (3.8)"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }

            // Morning Briefing Hero Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, ext.divider),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_briefing_1797357259552),
                        contentDescription = "Morning Briefing banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xFF0B1220).copy(alpha = 0.94f),
                                        Color(0xFF0B1220).copy(alpha = 0.72f),
                                        Color(0xFF0B1220).copy(alpha = 0.45f)
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    tint = ext.goldAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (prefs.briefingEnabled) {
                                        "DAILY ${String.format("%02d:%02d", prefs.briefingHour, prefs.briefingMinute)}"
                                    } else {
                                        "BRIEFING PAUSED"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = ext.goldAccent
                                )
                            }
                            Text(
                                text = "Morning Briefing",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFFE6EDF7)
                            )
                            Text(
                                text = "Notifications, tasks & budget summary offline/online",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF93A4BF)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        FilledTonalButton(
                            onClick = onRunBriefingNow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("home_play_briefing_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = "Play briefing",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Briefing")
                        }
                    }
                }
            }

            // Jarvis Studio & Realtime Terminal Card with 3-Dot Menu
            StitchGlassCard(
                modifier = Modifier.fillMaxWidth(),
                accentColor = MaterialTheme.colorScheme.primary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Jarvis Studio & Terminal", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Realtime shell • Command helper • REA • Video • ECC",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    StitchOverflowMenu(
                        contentDescription = "Jarvis Studio options",
                        testTag = "studio_card_more_menu",
                        actions = listOf(
                            StitchMenuAction("Open Realtime Terminal", Icons.Outlined.Terminal, onClick = { onOpenStudio(0) }),
                            StitchMenuAction("Open Jarvis & ECC", Icons.Outlined.AutoAwesome, onClick = { onOpenStudio(1) }),
                            StitchMenuAction("Open REA & Video", Icons.Outlined.PlayArrow, onClick = { onOpenStudio(2) }),
                            StitchMenuAction("Sync Live Skills", Icons.Outlined.CloudSync, onClick = onSyncOtaNow)
                        )
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { onOpenStudio(0) },
                        label = { Text("Realtime Terminal") },
                        modifier = Modifier.testTag("home_open_terminal_chip")
                    )
                    AssistChip(
                        onClick = { onOpenStudio(1) },
                        label = { Text("Jarvis & ECC") },
                        modifier = Modifier.testTag("home_open_ecc_chip")
                    )
                    AssistChip(
                        onClick = { onOpenStudio(2) },
                        label = { Text("REA & Video") },
                        modifier = Modifier.testTag("home_open_rea_chip")
                    )
                }
            }

            // Wake Word Toggle Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, ext.divider),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = "Wake word",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Wake word: \"${prefs.wakeWordPhrase}\"",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (prefs.wakeWordEnabled) {
                                    "Foreground mic service ON (uses extra battery)"
                                } else {
                                    "OFF — saves battery; use Hold-to-Talk anytime"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = prefs.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }
            }

            // Kill Switch Button
            Button(
                onClick = onToggleKillSwitch,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("kill_switch_button"),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (prefs.killSwitchActive) ext.success else ext.surfaceRaised,
                    contentColor = if (prefs.killSwitchActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.error
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (prefs.killSwitchActive) ext.success else MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                )
            ) {
                Icon(
                    imageVector = if (prefs.killSwitchActive) Icons.Outlined.Shield else Icons.Rounded.Close,
                    contentDescription = "Kill switch",
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (prefs.killSwitchActive) {
                        "Resume ${prefs.assistantName} (Kill Switch ON)"
                    } else {
                        "Kill Switch — Stop All Automation"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

fun formatCompactCount(count: Long): String = when {
    count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000.0)
    count >= 1_000 -> String.format("%.1fk", count / 1_000.0)
    else -> count.toString()
}
