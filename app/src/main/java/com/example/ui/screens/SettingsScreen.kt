package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.AssistantPreferences
import com.example.data.local.AuditLogEntity
import com.example.data.local.FamilyMemberEntity
import com.example.data.local.StoredKeysSnapshot
import com.example.model.AssistantMode
import com.example.model.LanguagePref
import com.example.model.LauncherAliasPreset
import com.example.model.OrbColorOption
import com.example.model.ProviderType
import com.example.model.SpeakerRole
import com.example.model.ToolName
import com.example.model.ToolPermissionMode
import com.example.model.TtsEngine
import com.example.model.VoicePersona
import com.example.ota.DynamicOtaSkill
import com.example.ota.LiveOtaState
import com.example.terminal.RepoInstallPlan
import com.example.terminal.TerminalLine
import com.example.ui.theme.LocalBabluColors

enum class SettingsSubPage(val title: String) {
    MENU("Settings"),
    MODELS("Models & Keys"),
    VOICE("Voice & Language"),
    LIVE_UPDATES("Live Updates & Skills"),
    MODES("Modes & Tool Gates"),
    PERSONALIZE("Personalize Assistant"),
    PERMISSIONS("Permissions & ColorOS Guide"),
    FAMILY("Family, Roles & Privacy"),
    TERMINAL("Developer > Terminal"),
    ABOUT("About & Attribution")
}

@Composable
fun SettingsScreen(
    prefs: AssistantPreferences,
    storedKeys: StoredKeysSnapshot,
    hindiPackStatus: String,
    activeVoiceBackend: String,
    lastVoiceError: String? = null,
    liveOtaState: LiveOtaState,
    isSyncingOta: Boolean,
    isBatteryOptIgnored: Boolean,
    isCallScreeningEnabled: Boolean,
    isNotificationListenerEnabled: Boolean,
    isWhatsappAccessibilityEnabled: Boolean,
    isRunningVideoBreakdown: Boolean,
    videoBreakdownResult: String?,
    isProbingApi: Boolean,
    apiProbeResult: String?,
    familyMembers: List<FamilyMemberEntity>,
    auditLogs: List<AuditLogEntity>,
    isTermuxInstalled: Boolean,
    terminalOutput: List<TerminalLine>,
    terminalHistory: List<String>,
    terminalRunning: Boolean,
    isInspectingRepo: Boolean,
    repoPlan: RepoInstallPlan?,
    onSaveModels: (ProviderType, ProviderType, String, String, String, String, StoredKeysSnapshot, Long, Boolean, Boolean) -> Unit,
    onTestActiveApi: () -> Unit,
    onRunVideoBreakdown: (String) -> Unit,
    onSelectLanguage: (LanguagePref) -> Unit,
    onSaveTts: (TtsEngine, Float, VoicePersona, Boolean) -> Unit,
    onSetOfflineSttPreferred: (Boolean) -> Unit,
    onTestHindiVoice: () -> Unit,
    onSyncOta: (String, String, Boolean, String) -> Unit,
    onPushLiveConfigToGitHub: (String, String) -> Unit = { _, _ -> },
    onSaveLivePrompt: (String) -> Unit,
    onUpsertLiveSkill: (DynamicOtaSkill) -> Unit,
    onDeleteLiveSkill: (String) -> Unit,
    onOpenUpdateDownload: (String) -> Unit,
    onRunLiveSkill: (DynamicOtaSkill) -> Unit,
    onSetMode: (AssistantMode) -> Unit,
    onSetFrankUnlocked: (Boolean) -> Unit,
    onSetToolPerm: (ToolName, ToolPermissionMode) -> Unit,
    onSavePersonalize: (String, String, String, OrbColorOption, LauncherAliasPreset) -> Unit,
    onSetDarkTheme: (Boolean) -> Unit,
    onSetWhatsappAutoSend: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSaveSafFolder: (Uri) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onSelectSpeaker: (SpeakerRole, String) -> Unit,
    onAddFamilyMember: (String, SpeakerRole, String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenStudio: () -> Unit
) {
    val ext = LocalBabluColors.current
    var activePage by remember { mutableStateOf(SettingsSubPage.MENU) }

    if (activePage != SettingsSubPage.MENU) {
        BackHandler { activePage = SettingsSubPage.MENU }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activePage != SettingsSubPage.MENU) {
                        IconButton(onClick = { activePage = SettingsSubPage.MENU }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Text(
                        text = if (activePage == SettingsSubPage.MENU) "${prefs.assistantName} Settings" else activePage.title,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            }

            when (activePage) {
                SettingsSubPage.MENU -> {
                    item {
                        SettingsMenuCard(Icons.Outlined.Key, "Models & Keys", "${prefs.activeProvider.label} • Keystore + Home Server", "settings_models") {
                            activePage = SettingsSubPage.MODELS
                        }
                    }
                    item {
                        SettingsMenuCard(Icons.Outlined.GraphicEq, "Voice & Language", "${prefs.ttsEngine.label} • ${prefs.voicePersona.label}", "settings_voice") {
                            activePage = SettingsSubPage.VOICE
                        }
                    }
                    item {
                        val updTag = if (liveOtaState.availableUpdate?.isUpdateAvailable == true) " • Update Ready!" else ""
                        SettingsMenuCard(
                            Icons.Outlined.SystemUpdate,
                            "Live Updates & Skills (No APK)",
                            "Config v${liveOtaState.configVersion} • ${liveOtaState.dynamicSkills.size} live skills$updTag",
                            "settings_live_updates"
                        ) {
                            activePage = SettingsSubPage.LIVE_UPDATES
                        }
                    }
                    item {
                        SettingsMenuCard(Icons.Outlined.Tune, "Modes & Tool Gates", "${prefs.activeMode.label} • Ask / Auto / Off", "settings_modes") {
                            activePage = SettingsSubPage.MODES
                        }
                    }
                    item {
                        SettingsMenuCard(Icons.Outlined.Person, "Personalize", "Name (${prefs.assistantName}), wake word, orb, theme", "settings_personalize") {
                            activePage = SettingsSubPage.PERSONALIZE
                        }
                    }
                    item {
                        SettingsMenuCard(Icons.Outlined.Shield, "Permissions & ColorOS Guide", "SAF folder, WhatsApp Accessibility, Realme guide", "settings_permissions") {
                            activePage = SettingsSubPage.PERMISSIONS
                        }
                    }
                    item {
                        SettingsMenuCard(Icons.Outlined.Group, "Family, Roles & Privacy", "${prefs.speakerName} (${prefs.speakerRole.label}) • Audit log", "settings_family") {
                            activePage = SettingsSubPage.FAMILY
                        }
                    }
                    item {
                        SettingsMenuCard(Icons.Outlined.Terminal, "Developer > Jarvis Studio & Terminal", "Realtime shell, command helper, REA, ECC & Termux", "settings_terminal") {
                            onOpenStudio()
                        }
                    }
                    item {
                        SettingsMenuCard(Icons.Outlined.Info, "About & Open-Source Attribution", "${prefs.assistantName} v1.0 • Apache-2.0 / MIT credits", "settings_about") {
                            activePage = SettingsSubPage.ABOUT
                        }
                    }
                }

                SettingsSubPage.MODELS -> item {
                    ModelsAndKeysSection(
                        prefs = prefs,
                        storedKeys = storedKeys,
                        isProbingApi = isProbingApi,
                        apiProbeResult = apiProbeResult,
                        isRunningVideoBreakdown = isRunningVideoBreakdown,
                        videoBreakdownResult = videoBreakdownResult,
                        onSave = onSaveModels,
                        onTestActiveApi = onTestActiveApi,
                        onRunVideoBreakdown = onRunVideoBreakdown
                    )
                }

                SettingsSubPage.VOICE -> item {
                    VoiceAndLanguageSection(
                        prefs = prefs,
                        hindiPackStatus = hindiPackStatus,
                        activeVoiceBackend = activeVoiceBackend,
                        lastVoiceError = lastVoiceError,
                        onSelectLanguage = onSelectLanguage,
                        onSaveTts = onSaveTts,
                        onSetOfflineSttPreferred = onSetOfflineSttPreferred,
                        onTestHindiVoice = onTestHindiVoice
                    )
                }

                SettingsSubPage.LIVE_UPDATES -> item {
                    LiveUpdatesAndSkillsSection(
                        liveOtaState = liveOtaState,
                        savedGithubToken = storedKeys.githubToken,
                        isSyncingOta = isSyncingOta,
                        onSyncOta = onSyncOta,
                        onPushLiveConfigToGitHub = onPushLiveConfigToGitHub,
                        onSaveLivePrompt = onSaveLivePrompt,
                        onUpsertLiveSkill = onUpsertLiveSkill,
                        onDeleteLiveSkill = onDeleteLiveSkill,
                        onOpenUpdateDownload = onOpenUpdateDownload,
                        onRunLiveSkill = onRunLiveSkill
                    )
                }

                SettingsSubPage.MODES -> item {
                    ModesAndToolsSection(prefs, onSetMode, onSetFrankUnlocked, onSetToolPerm)
                }

                SettingsSubPage.PERSONALIZE -> item {
                    PersonalizeSection(prefs, onSavePersonalize, onSetDarkTheme)
                }

                SettingsSubPage.PERMISSIONS -> item {
                    PermissionsAndColorOsSection(
                        prefs = prefs,
                        isBatteryIgnored = isBatteryOptIgnored,
                        isCallScreeningEnabled = isCallScreeningEnabled,
                        isNotificationListenerEnabled = isNotificationListenerEnabled,
                        isWhatsappAccessibilityEnabled = isWhatsappAccessibilityEnabled,
                        onSetWhatsappAutoSend = onSetWhatsappAutoSend,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onSaveSafFolder = onSaveSafFolder,
                        onOpenBatterySettings = onOpenBatterySettings,
                        onOpenDndSettings = onOpenDndSettings,
                        onOpenOverlaySettings = onOpenOverlaySettings,
                        onOpenAppSettings = onOpenAppSettings,
                        onRequestCallScreeningRole = onRequestCallScreeningRole,
                        onOpenNotificationListenerSettings = onOpenNotificationListenerSettings
                    )
                }

                SettingsSubPage.FAMILY -> item {
                    FamilyAndPrivacySection(prefs, familyMembers, auditLogs, onSelectSpeaker, onAddFamilyMember, onClearHistory)
                }

                SettingsSubPage.ABOUT -> item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, ext.divider),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${prefs.assistantName} — \"Bolo. Ho jayega.\"", style = MaterialTheme.typography.titleMedium)
                            Text("Personal voice-first Android assistant built for Android 10+ (Realme 5s / 4 GB RAM target) with Phase 1-3 offline resilience, WorkManager briefings, zero-permission SAF search, and BYOK encryption.", style = MaterialTheme.typography.bodyMedium)
                            Text("Architecture inspirations & License Attributions:", style = MaterialTheme.typography.labelLarge)
                            Text("• open-jarvis/openjarvis (Apache-2.0): local-first router & home server concept.", style = MaterialTheme.typography.bodySmall)
                            Text("• JuneYaooo/rea-video (Apache-2.0): optional Phase 3 home-server video breakdown skill.", style = MaterialTheme.typography.bodySmall)
                            Text("• affaan-m/ECC & morluto/rea (MIT): dev workflow patterns.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                SettingsSubPage.TERMINAL -> Unit
            }
        }
    }
}

@Composable
private fun SettingsMenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    val ext = LocalBabluColors.current
    Card(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, ext.divider),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
