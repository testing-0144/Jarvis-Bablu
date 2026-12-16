package com.example

import android.Manifest
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.model.AssistantMode
import com.example.ui.BabluViewModel
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.JarvisStudioScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.RulesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.BabluTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable object ChatRoute
@Serializable object RulesRoute
@Serializable object DashboardRoute
@Serializable object SettingsRoute
@Serializable data class StudioRoute(val initialTab: Int = 0)

private data class NavTab(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : FragmentActivity() {

    private val viewModel: BabluViewModel by viewModels()
    private var lastCheck = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            BabluTheme(darkTheme = prefs.darkTheme) {
                if (!prefs.firstRunCompleted) {
                    OnboardingScreen(
                        onComplete = { name, owner, color, mode ->
                            viewModel.completeFirstRun(name, owner, color, mode)
                        }
                    )
                } else {
                    BabluMainShell(viewModel = viewModel, activity = this)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (System.currentTimeMillis() - lastCheck < 600_000L) return
        lastCheck = System.currentTimeMillis()
        lifecycleScope.launch {
            val ota = (application as BabluApplication).liveOtaConfigManager
            val s = ota.getSnapshot()
            if (s.autoSyncOnLaunch && (s.releaseCheckUrl.isNotBlank() || s.manifestUrl.isNotBlank())) {
                val res = ota.syncNow()
                if (res.isSuccess && ota.getSnapshot().availableUpdate?.isUpdateAvailable == true) {
                    viewModel.resetUpdateDialogDismissed()
                }
            }
        }
    }
}

@Composable
private fun BabluMainShell(
    viewModel: BabluViewModel,
    activity: FragmentActivity
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val keys by viewModel.storedKeys.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val familyMembers by viewModel.familyMembers.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val scheduledTasks by viewModel.scheduledTasks.collectAsStateWithLifecycle()
    val safResults by viewModel.safResults.collectAsStateWithLifecycle()
    val isRunningVideoBreakdown by viewModel.isRunningVideoBreakdown.collectAsStateWithLifecycle()
    val videoBreakdownResult by viewModel.videoBreakdownResult.collectAsStateWithLifecycle()
    val monthlyTokens by viewModel.monthlyTokens.collectAsStateWithLifecycle()
    val todayTokens by viewModel.todayTokens.collectAsStateWithLifecycle()
    val monthlyCostUsd by viewModel.monthlyCostUsd.collectAsStateWithLifecycle()
    val providerBreakdown by viewModel.providerBreakdown.collectAsStateWithLifecycle()
    val modelBreakdown by viewModel.modelBreakdown.collectAsStateWithLifecycle()
    val recentTokenUsage by viewModel.recentTokenUsage.collectAsStateWithLifecycle()
    val todayCommands by viewModel.todayCommands.collectAsStateWithLifecycle()
    val todayCalls by viewModel.todayCalls.collectAsStateWithLifecycle()
    val todayMessages by viewModel.todayMessages.collectAsStateWithLifecycle()
    val orbState by viewModel.orbState.collectAsStateWithLifecycle()
    val isListening by viewModel.voiceRecognizer.isListening.collectAsStateWithLifecycle()
    val partialText by viewModel.voiceRecognizer.partialText.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.voiceRecognizer.rmsLevel.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceRecognizer.errorMessage.collectAsStateWithLifecycle()
    val isThinking by viewModel.isThinking.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val lastReply by viewModel.lastAssistantReply.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val hindiStatus by viewModel.ttsManager.hindiPackStatus.collectAsStateWithLifecycle()
    val isMicRunning by viewModel.isMicServiceRunning.collectAsStateWithLifecycle()
    val terminalOutput by viewModel.terminalOutput.collectAsStateWithLifecycle()
    val terminalHistory by viewModel.terminalHistory.collectAsStateWithLifecycle()
    val terminalRunning by viewModel.terminalRunning.collectAsStateWithLifecycle()
    val terminalCurrentDir by viewModel.terminalCurrentDir.collectAsStateWithLifecycle()
    val nlSuggestion by viewModel.nlCommandSuggestion.collectAsStateWithLifecycle()
    val isSuggestingCommand by viewModel.isSuggestingCommand.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val selectedAppInfo by viewModel.selectedAppInfo.collectAsStateWithLifecycle()
    val reaAiResult by viewModel.reaAiResult.collectAsStateWithLifecycle()
    val isRunningReaAi by viewModel.isRunningReaAi.collectAsStateWithLifecycle()
    val isInspectingRepo by viewModel.isInspectingRepo.collectAsStateWithLifecycle()
    val repoPlan by viewModel.repoInstallPlan.collectAsStateWithLifecycle()
    val repoSnapshot by viewModel.githubRepoSnapshot.collectAsStateWithLifecycle()
    val isRunningEcc by viewModel.isRunningEcc.collectAsStateWithLifecycle()
    val eccResult by viewModel.eccResult.collectAsStateWithLifecycle()
    val isProbingApi by viewModel.isProbingApi.collectAsStateWithLifecycle()
    val apiProbeResult by viewModel.apiProbeResult.collectAsStateWithLifecycle()
    val localVideoInfo by viewModel.localVideoInfo.collectAsStateWithLifecycle()
    val geofenceStatus by viewModel.geofenceSyncStatus.collectAsStateWithLifecycle()
    val recentNotifications by viewModel.recentNotifications.collectAsStateWithLifecycle()
    val activeVoiceBackend by viewModel.activeVoiceBackend.collectAsStateWithLifecycle()
    val lastVoiceError by viewModel.lastVoiceError.collectAsStateWithLifecycle()
    val isGeminiLiveActive by viewModel.isGeminiLiveActive.collectAsStateWithLifecycle()
    val geminiLiveStatus by viewModel.geminiLiveStatus.collectAsStateWithLifecycle()
    val liveOtaState by viewModel.liveOtaState.collectAsStateWithLifecycle()
    val isSyncingOta by viewModel.isSyncingOta.collectAsStateWithLifecycle()
    val updateDialogDismissed by viewModel.updateDialogDismissed.collectAsStateWithLifecycle()

    val geminiLiveMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startGeminiLiveVoice()
        } else {
            viewModel.openAppDetailsSettings()
        }
    }

    val callScreenRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { }

    fun requestCallScreeningRole() {
        val roleIntent = viewModel.getCallScreeningRoleIntent()
        if (roleIntent != null) {
            callScreenRoleLauncher.launch(roleIntent)
        } else {
            viewModel.openAppDetailsSettings()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val tabs = remember {
        listOf(
            NavTab(HomeRoute, "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
            NavTab(ChatRoute, "Chat", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chat"),
            NavTab(RulesRoute, "Rules", Icons.Rounded.LocationOn, Icons.Outlined.LocationOn, "nav_rules"),
            NavTab(DashboardRoute, "Stats", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
            NavTab(SettingsRoute, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
        )
    }

    fun navigateToTab(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val availableUpdate = liveOtaState.availableUpdate
    if (availableUpdate != null && availableUpdate.isUpdateAvailable && !updateDialogDismissed) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateDialog() },
            title = {
                Text("New Update Available (${availableUpdate.latestVersionName})")
            },
            text = {
                Text(
                    availableUpdate.releaseNotes.ifBlank {
                        "Naya update ready hai. Download karne ke liye 'Update Now' par tap karein."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.openUpdateDownload(availableUpdate.downloadUrl) },
                    modifier = Modifier.testTag("ota_update_dialog_confirm")
                ) {
                    Text("Update Now")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissUpdateDialog() },
                    modifier = Modifier.testTag("ota_update_dialog_dismiss")
                ) {
                    Text("Later")
                }
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                val effectiveProvider = keys.effectiveActiveProvider(prefs.activeProvider)
                val effectiveLabel = if (effectiveProvider == com.example.model.ProviderType.CUSTOM) {
                    com.example.brain.ApiKeyClassifier.detect(keys.customApiKey)?.serviceName ?: effectiveProvider.label
                } else {
                    effectiveProvider?.label ?: prefs.activeProvider.label
                }
                val activeProviderMatches = modelBreakdown.filter { m ->
                    m.provider.equals(effectiveLabel, ignoreCase = true) ||
                        effectiveLabel.contains(m.provider, ignoreCase = true) ||
                        m.provider.contains(effectiveLabel, ignoreCase = true)
                }
                val activeApiTokensUsed = activeProviderMatches.sumOf { it.totalTokens }
                val activeApiCostUsd = activeProviderMatches.sumOf { it.totalUsd }

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            prefs = prefs,
                            orbState = orbState,
                            rmsLevel = rmsLevel,
                            partialTranscript = partialText,
                            lastReply = lastReply,
                            voiceError = voiceError,
                            cloudVoiceError = lastVoiceError,
                            isGeminiLiveActive = isGeminiLiveActive,
                            geminiLiveStatus = geminiLiveStatus,
                            isOnline = viewModel.isNetworkOnline(),
                            hasActiveKey = keys.hasAnyOnlineLlmKey(),
                            effectiveProviderLabel = effectiveLabel,
                            monthlyTokensUsed = monthlyTokens,
                            activeApiTokensUsed = activeApiTokensUsed,
                            activeApiCostUsd = activeApiCostUsd,
                            onHoldTalkStart = { viewModel.startVoiceCapture() },
                            onHoldTalkStop = { viewModel.stopVoiceCapture() },
                            onToggleGeminiLive = {
                                if (isGeminiLiveActive) {
                                    viewModel.stopGeminiLiveVoice()
                                } else if (viewModel.voiceRecognizer.hasRecordPermission()) {
                                    viewModel.startGeminiLiveVoice()
                                } else {
                                    geminiLiveMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            onToggleWakeWord = { viewModel.toggleWakeWord(it) },
                            onToggleKillSwitch = { viewModel.toggleKillSwitch() },
                            onCycleMode = {
                                val available = AssistantMode.entries.filter {
                                    it != AssistantMode.FRANK || prefs.frankModeUnlocked
                                }
                                val nextIdx = (available.indexOf(prefs.activeMode) + 1) % available.size
                                viewModel.setMode(available[nextIdx])
                            },
                            onRunBriefingNow = { viewModel.runBriefingNow() },
                            onOpenChat = { navigateToTab(ChatRoute) },
                            onOpenRules = { navigateToTab(RulesRoute) },
                            onOpenDashboard = { navigateToTab(DashboardRoute) },
                            onOpenSettings = { navigateToTab(SettingsRoute) },
                            onOpenStudio = { tabIndex ->
                                navController.navigate(StudioRoute(initialTab = tabIndex))
                            },
                            onTestActiveApi = { viewModel.runLiveApiProbeToBanner() },
                            onSyncOtaNow = {
                                viewModel.syncLiveOtaNow(
                                    liveOtaState.manifestUrl,
                                    liveOtaState.releaseCheckUrl,
                                    liveOtaState.autoSyncOnLaunch
                                )
                            },
                            onToggleDarkTheme = { viewModel.setDarkTheme(!prefs.darkTheme) },
                            onSpeakText = { viewModel.ttsManager.speak(it, overrideSilentCheck = true) },
                            onStopSpeaking = { viewModel.ttsManager.stopSpeaking() },
                            onCopyText = { viewModel.copyToClipboard("Bablu Reply", it) },
                            onShareText = { viewModel.shareText("Bablu Response", it) }
                        )
                    }

                    composable<ChatRoute> {
                        ChatScreen(
                            prefs = prefs,
                            messages = messages,
                            safResults = safResults,
                            isThinking = isThinking,
                            streamingReply = streamingReply,
                            isListening = isListening,
                            effectiveProviderLabel = effectiveLabel,
                            monthlyTokensUsed = monthlyTokens,
                            onSendMessage = { txt, uri, name ->
                                viewModel.sendUserMessage(txt, "text", uri, name)
                            },
                            onConfirmTool = { msg -> viewModel.confirmToolAction(msg, activity) },
                            onCancelTool = { msg -> viewModel.cancelToolAction(msg) },
                            onStartVoice = { viewModel.startVoiceCapture() },
                            onStopVoice = { viewModel.stopVoiceCapture() },
                            onClearChat = { viewModel.clearHistoryAndLogs() },
                            onDeleteMessage = { viewModel.deleteChatMessage(it) },
                            onCopyMessage = { viewModel.copyToClipboard("Chat Message", it) },
                            onSpeakMessage = { viewModel.ttsManager.speak(it, overrideSilentCheck = true) },
                            onShareMessage = { viewModel.shareText("Bablu Chat", it) },
                            onExportTranscript = { viewModel.exportChatTranscript() },
                            onSyncOtaNow = {
                                viewModel.syncLiveOtaNow(
                                    liveOtaState.manifestUrl,
                                    liveOtaState.releaseCheckUrl,
                                    liveOtaState.autoSyncOnLaunch
                                )
                            },
                            onOpenDashboard = { navigateToTab(DashboardRoute) },
                            onToggleSilentMode = {
                                val nextMode = if (prefs.activeMode == AssistantMode.SILENT) {
                                    AssistantMode.FRIENDLY
                                } else {
                                    AssistantMode.SILENT
                                }
                                viewModel.setMode(nextMode)
                            },
                            onSaveSafFolder = { viewModel.saveSafFolder(it) },
                            onSearchSafFiles = { viewModel.searchSafFiles(it) },
                            onSummarizeSafItem = { viewModel.summarizeSafItem(it) },
                            onShareSafItem = { viewModel.shareSafItem(it) }
                        )
                    }

                    composable<RulesRoute> {
                        RulesScreen(
                            prefs = prefs,
                            rules = rules,
                            geofenceStatus = geofenceStatus,
                            hasLocationPermission = viewModel.geofenceManager.hasLocationPermission(),
                            isCallScreeningEnabled = viewModel.isCallScreeningRoleHeld(),
                            isNotificationListenerEnabled = viewModel.isNotificationListenerEnabled(),
                            onUpsertRule = { viewModel.upsertRule(it) },
                            onApplyRuleNow = { viewModel.applyRuleNow(it) },
                            onDeleteRule = { viewModel.deleteLocationRule(it) },
                            onDuplicateRule = { viewModel.duplicateLocationRule(it) },
                            onSetLocationMode = { viewModel.setLocationMode(it) },
                            onSyncGeofences = { viewModel.syncGeofences() },
                            onRequestCallScreeningRole = { requestCallScreeningRole() },
                            onOpenNotificationListenerSettings = { viewModel.openNotificationListenerSettings() }
                        )
                    }

                    composable<DashboardRoute> {
                        DashboardScreen(
                            prefs = prefs,
                            todayTokens = todayTokens,
                            monthlyTokens = monthlyTokens,
                            monthlyCostUsd = monthlyCostUsd,
                            providerBreakdown = providerBreakdown,
                            modelBreakdown = modelBreakdown,
                            recentTokenUsage = recentTokenUsage,
                            todayCommands = todayCommands,
                            todayCalls = todayCalls,
                            todayMessages = todayMessages,
                            familyMembers = familyMembers,
                            auditLogs = auditLogs,
                            scheduledTasks = scheduledTasks,
                            isMicServiceRunning = isMicRunning,
                            isBatteryOptIgnored = viewModel.isBatteryOptimizationIgnored(),
                            hasMicPermission = viewModel.voiceRecognizer.hasRecordPermission(),
                            geofenceStatus = geofenceStatus,
                            isCallScreeningEnabled = viewModel.isCallScreeningRoleHeld(),
                            isNotificationListenerEnabled = viewModel.isNotificationListenerEnabled(),
                            capturedNotifCount = recentNotifications.size,
                            onUpdateBriefingSchedule = { enabled, hour, minute ->
                                viewModel.updateBriefingSchedule(enabled, hour, minute)
                            },
                            onRunBriefingNow = { viewModel.runBriefingNow() },
                            onUpsertScheduledTask = { viewModel.upsertScheduledTask(it) },
                            onDeleteScheduledTask = { viewModel.deleteScheduledTask(it) },
                            onTestActiveApi = { viewModel.runLiveApiProbeToBanner() },
                            onExportReport = { viewModel.exportUsageReport() },
                            onClearUsageAndAudit = { viewModel.clearHistoryAndLogs() },
                            onOpenModelsSettings = { navigateToTab(SettingsRoute) }
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            prefs = prefs,
                            storedKeys = keys,
                            hindiPackStatus = hindiStatus,
                            activeVoiceBackend = activeVoiceBackend,
                            lastVoiceError = lastVoiceError,
                            liveOtaState = liveOtaState,
                            isSyncingOta = isSyncingOta,
                            isBatteryOptIgnored = viewModel.isBatteryOptimizationIgnored(),
                            isCallScreeningEnabled = viewModel.isCallScreeningRoleHeld(),
                            isNotificationListenerEnabled = viewModel.isNotificationListenerEnabled(),
                            isWhatsappAccessibilityEnabled = viewModel.isWhatsappAccessibilityEnabled(),
                            isRunningVideoBreakdown = isRunningVideoBreakdown,
                            videoBreakdownResult = videoBreakdownResult,
                            isProbingApi = isProbingApi,
                            apiProbeResult = apiProbeResult,
                            familyMembers = familyMembers,
                            auditLogs = auditLogs,
                            isTermuxInstalled = viewModel.terminalRunner.isTermuxInstalled(),
                            terminalOutput = terminalOutput,
                            terminalHistory = terminalHistory,
                            terminalRunning = terminalRunning,
                            isInspectingRepo = isInspectingRepo,
                            repoPlan = repoPlan,
                            onSaveModels = { a, f, gm, om, cm, cus, k, lim, autoOff, runTest ->
                                viewModel.saveProviderConfig(a, f, gm, om, cm, cus, k, lim, autoOff, runTest)
                            },
                            onTestActiveApi = { viewModel.runLiveApiProbeInline() },
                            onRunVideoBreakdown = { url -> viewModel.runHomeServerVideoBreakdown(url) },
                            onSelectLanguage = { viewModel.setLanguagePref(it) },
                            onSaveTts = { eng, rate, persona, stream ->
                                viewModel.saveTtsConfig(eng, rate, persona, stream)
                            },
                            onSetOfflineSttPreferred = { viewModel.setOfflineSttPreferred(it) },
                            onTestHindiVoice = { viewModel.testHindiVoice() },
                            onSyncOta = { mUrl, rUrl, auto, ghTok ->
                                viewModel.syncLiveOtaNow(mUrl, rUrl, auto, ghTok)
                            },
                            onPushLiveConfigToGitHub = { repoIn, ghTok ->
                                viewModel.pushLiveConfigToGitHub(repoIn, ghTok)
                            },
                            onSaveLivePrompt = { viewModel.saveLivePromptAddendum(it) },
                            onUpsertLiveSkill = { viewModel.upsertLiveSkill(it) },
                            onDeleteLiveSkill = { viewModel.deleteLiveSkill(it) },
                            onOpenUpdateDownload = { viewModel.openUpdateDownload(it) },
                            onRunLiveSkill = { skill ->
                                viewModel.sendUserMessage(skill.triggerPhrase, "text")
                                navigateToTab(ChatRoute)
                            },
                            onSetMode = { viewModel.setMode(it) },
                            onSetFrankUnlocked = { viewModel.setFrankUnlocked(it) },
                            onSetToolPerm = { t, m -> viewModel.setToolPermission(t, m) },
                            onSavePersonalize = { n, o, w, c, al -> viewModel.savePersonalization(n, o, w, c, al) },
                            onSetDarkTheme = { viewModel.setDarkTheme(it) },
                            onSetWhatsappAutoSend = { viewModel.setWhatsappAutoSend(it) },
                            onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings() },
                            onSaveSafFolder = { viewModel.saveSafFolder(it) },
                            onOpenBatterySettings = { viewModel.openBatteryOptimizationSettings() },
                            onOpenDndSettings = { viewModel.openDndAccessSettings() },
                            onOpenOverlaySettings = { viewModel.openOverlayPermissionSettings() },
                            onOpenAppSettings = { viewModel.openAppDetailsSettings() },
                            onRequestCallScreeningRole = { requestCallScreeningRole() },
                            onOpenNotificationListenerSettings = { viewModel.openNotificationListenerSettings() },
                            onSelectSpeaker = { r, n -> viewModel.setSpeaker(r, n) },
                            onAddFamilyMember = { n, r, rel -> viewModel.addFamilyMember(n, r, rel) },
                            onClearHistory = { viewModel.clearHistoryAndLogs() },
                            onOpenStudio = { navController.navigate(StudioRoute(initialTab = 0)) }
                        )
                    }

                    composable<StudioRoute> { entry ->
                        val args = entry.toRoute<StudioRoute>()
                        JarvisStudioScreen(
                            prefs = prefs,
                            isOwner = prefs.speakerRole == com.example.model.SpeakerRole.OWNER,
                            isOnline = viewModel.isNetworkOnline(),
                            isTermuxInstalled = viewModel.terminalRunner.isTermuxInstalled(),
                            currentDir = terminalCurrentDir,
                            outputLines = terminalOutput,
                            history = terminalHistory,
                            isRunning = terminalRunning,
                            nlSuggestion = nlSuggestion,
                            isSuggestingCommand = isSuggestingCommand,
                            installedApps = installedApps,
                            selectedApp = selectedAppInfo,
                            reaAiResult = reaAiResult,
                            isRunningReaAi = isRunningReaAi,
                            isInspectingRepo = isInspectingRepo,
                            repoPlan = repoPlan,
                            repoSnapshot = repoSnapshot,
                            isRunningEcc = isRunningEcc,
                            eccResult = eccResult,
                            isRunningVideoBreakdown = isRunningVideoBreakdown,
                            videoBreakdownResult = videoBreakdownResult,
                            localVideoInfo = localVideoInfo,
                            initialTab = args.initialTab,
                            onRunCommand = { cmd, termux ->
                                viewModel.executeTerminalWithSafetyGate(cmd, termux, activity)
                            },
                            onSendStdin = { viewModel.sendTerminalStdin(it) },
                            onStopProcess = { viewModel.terminalRunner.stopActiveProcess() },
                            onClearOutput = { viewModel.terminalRunner.clearOutput() },
                            onSuggestCommand = { q, useAi -> viewModel.suggestTerminalCommand(q, useAi) },
                            onRefreshApps = { viewModel.refreshInstalledApps(it) },
                            onSelectApp = { viewModel.selectInstalledApp(it) },
                            onExplainApp = { viewModel.explainSelectedAppWithRea(it) },
                            onInspectRepo = { viewModel.inspectGitHubRepoFull(it) },
                            onDismissRepoPlan = { viewModel.clearRepoPlan() },
                            onRunEccWorkflow = { wf, input -> viewModel.runEccWorkflow(wf, input) },
                            onPickLocalVideo = { viewModel.inspectLocalVideoUri(it) },
                            onRunVideoBreakdown = { url, uri, notes ->
                                viewModel.runVideoBreakdownHybrid(url, uri, notes)
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
