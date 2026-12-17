package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BabluApplication
import com.example.brain.ApiKeyClassifier
import com.example.brain.LocalVideoInfo
import com.example.calls.BabluCallScreeningService
import com.example.data.local.AssistantPreferences
import com.example.data.local.AuditLogEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.FamilyMemberEntity
import com.example.data.local.LocationRuleEntity
import com.example.data.local.ModelTokenSummary
import com.example.data.local.ProviderTokenSummary
import com.example.data.local.ScheduledTaskEntity
import com.example.data.local.StoredKeysSnapshot
import com.example.data.local.TokenUsageEntity
import com.example.files.IndexedSafItem
import com.example.model.AssistantMode
import com.example.model.LanguagePref
import com.example.model.LauncherAliasPreset
import com.example.model.LocationMode
import com.example.model.OrbColorOption
import com.example.model.OrbState
import com.example.model.ProviderType
import com.example.model.SpeakerRole
import com.example.model.ToolName
import com.example.model.ToolPermissionMode
import com.example.model.TtsEngine
import com.example.model.VoicePersona
import com.example.notifications.BabluNotificationListenerService
import com.example.notifications.CapturedNotification
import com.example.ota.DynamicOtaSkill
import com.example.ota.LiveOtaState
import com.example.schedule.BriefingScheduler
import com.example.security.BiometricGate
import com.example.terminal.CommandCatalog
import com.example.terminal.GitHubRepoSnapshot
import com.example.terminal.InstalledAppInfo
import com.example.terminal.NaturalLanguageCommandSuggestion
import com.example.terminal.RepoInstallPlan
import com.example.terminal.TerminalLine
import com.example.voice.BabluMicService
import com.example.voice.GeminiLiveClient
import com.example.whatsapp.WhatsAppAccessibilityBridge
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

class BabluViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BabluApplication
    private val repo = app.repository
    private val brainRouter = app.brainRouter
    private val toolExecutor = app.toolExecutor
    private val safFileAssistant = app.safFileAssistant
    private val homeServerSkills = app.homeServerSkills
    private val reaEccEngine = app.reaEccEngine
    private val liveOtaManager = app.liveOtaConfigManager
    val geofenceManager = app.geofenceManager
    val ttsManager = app.ttsManager
    val voiceRecognizer = app.voiceRecognizer
    val terminalRunner = app.terminalRunner

    val geofenceSyncStatus: StateFlow<String> = geofenceManager.syncStatus
    val activeVoiceBackend: StateFlow<String> = ttsManager.activeVoiceBackend
    val lastVoiceError: StateFlow<String?> = ttsManager.lastVoiceError
    val liveOtaState: StateFlow<LiveOtaState> = liveOtaManager.stateFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LiveOtaState())
    val recentNotifications: StateFlow<List<CapturedNotification>> =
        BabluNotificationListenerService.recentNotifications

    val preferences: StateFlow<AssistantPreferences> = repo.nameStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AssistantPreferences())

    val storedKeys: StateFlow<StoredKeysSnapshot> = repo.keyVault.snapshotFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StoredKeysSnapshot())

    val messages: StateFlow<List<ChatMessageEntity>> = repo.observeMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rules: StateFlow<List<LocationRuleEntity>> = repo.observeRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val familyMembers: StateFlow<List<FamilyMemberEntity>> = repo.observeFamilyMembers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = repo.observeAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val monthlyTokens: StateFlow<Long> = repo.observeMonthlyTokens()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val todayTokens: StateFlow<Long> = repo.observeTodayTokens()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val monthlyCostUsd: StateFlow<Double> = repo.observeMonthlyCostUsd()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val providerBreakdown: StateFlow<List<ProviderTokenSummary>> = repo.observeMonthlyProviderBreakdown()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val modelBreakdown: StateFlow<List<ModelTokenSummary>> = repo.observeMonthlyModelBreakdown()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentTokenUsage: StateFlow<List<TokenUsageEntity>> = repo.observeRecentTokenUsage(25)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todayCommands: StateFlow<Int> = repo.observeTodayCommandsCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val todayCalls: StateFlow<Int> = repo.observeTodayCallsCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val todayMessages: StateFlow<Int> = repo.observeTodayMessagesCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val terminalOutput: StateFlow<List<TerminalLine>> = terminalRunner.outputLines
    val terminalHistory: StateFlow<List<String>> = terminalRunner.history
    val terminalRunning: StateFlow<Boolean> = terminalRunner.isRunning
    val terminalCurrentDir: StateFlow<String> = terminalRunner.currentDir

    val scheduledTasks: StateFlow<List<ScheduledTaskEntity>> = repo.observeScheduledTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isMicServiceRunning: StateFlow<Boolean> = BabluMicService.isRunning

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val _lastAssistantReply = MutableStateFlow("")
    val lastAssistantReply: StateFlow<String> = _lastAssistantReply.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _repoInstallPlan = MutableStateFlow<RepoInstallPlan?>(null)
    val repoInstallPlan: StateFlow<RepoInstallPlan?> = _repoInstallPlan.asStateFlow()

    private val _githubRepoSnapshot = MutableStateFlow<GitHubRepoSnapshot?>(null)
    val githubRepoSnapshot: StateFlow<GitHubRepoSnapshot?> = _githubRepoSnapshot.asStateFlow()

    private val _isInspectingRepo = MutableStateFlow(false)
    val isInspectingRepo: StateFlow<Boolean> = _isInspectingRepo.asStateFlow()

    private val _safResults = MutableStateFlow<List<IndexedSafItem>>(emptyList())
    val safResults: StateFlow<List<IndexedSafItem>> = _safResults.asStateFlow()

    private val _videoBreakdownResult = MutableStateFlow<String?>(null)
    val videoBreakdownResult: StateFlow<String?> = _videoBreakdownResult.asStateFlow()

    private val _isRunningVideoBreakdown = MutableStateFlow(false)
    val isRunningVideoBreakdown: StateFlow<Boolean> = _isRunningVideoBreakdown.asStateFlow()

    private val _localVideoInfo = MutableStateFlow<LocalVideoInfo?>(null)
    val localVideoInfo: StateFlow<LocalVideoInfo?> = _localVideoInfo.asStateFlow()

    private val _nlCommandSuggestion = MutableStateFlow<NaturalLanguageCommandSuggestion?>(null)
    val nlCommandSuggestion: StateFlow<NaturalLanguageCommandSuggestion?> = _nlCommandSuggestion.asStateFlow()

    private val _isSuggestingCommand = MutableStateFlow(false)
    val isSuggestingCommand: StateFlow<Boolean> = _isSuggestingCommand.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _selectedAppInfo = MutableStateFlow<InstalledAppInfo?>(null)
    val selectedAppInfo: StateFlow<InstalledAppInfo?> = _selectedAppInfo.asStateFlow()

    private val _reaAiResult = MutableStateFlow<String?>(null)
    val reaAiResult: StateFlow<String?> = _reaAiResult.asStateFlow()

    private val _isRunningReaAi = MutableStateFlow(false)
    val isRunningReaAi: StateFlow<Boolean> = _isRunningReaAi.asStateFlow()

    private val _eccResult = MutableStateFlow<String?>(null)
    val eccResult: StateFlow<String?> = _eccResult.asStateFlow()

    private val _isRunningEcc = MutableStateFlow(false)
    val isRunningEcc: StateFlow<Boolean> = _isRunningEcc.asStateFlow()

    private val _isProbingApi = MutableStateFlow(false)
    val isProbingApi: StateFlow<Boolean> = _isProbingApi.asStateFlow()

    private val _apiProbeResult = MutableStateFlow<String?>(null)
    val apiProbeResult: StateFlow<String?> = _apiProbeResult.asStateFlow()

    private val _isSyncingOta = MutableStateFlow(false)
    val isSyncingOta: StateFlow<Boolean> = _isSyncingOta.asStateFlow()

    private val _updateDialogDismissed = MutableStateFlow(false)
    val updateDialogDismissed: StateFlow<Boolean> = _updateDialogDismissed.asStateFlow()

    private val _isGeminiLiveActive = MutableStateFlow(false)
    val isGeminiLiveActive: StateFlow<Boolean> = _isGeminiLiveActive.asStateFlow()

    private val _geminiLiveStatus = MutableStateFlow<String?>(null)
    val geminiLiveStatus: StateFlow<String?> = _geminiLiveStatus.asStateFlow()

    private var geminiLiveClient: GeminiLiveClient? = null
    private var activeTurnJob: Job? = null

    private val voiceActivityFlow = combine(
        voiceRecognizer.isListening,
        _isGeminiLiveActive
    ) { listening, geminiLive ->
        listening || geminiLive
    }

    val orbState: StateFlow<OrbState> = combine(
        voiceActivityFlow,
        _isThinking,
        ttsManager.isSpeaking,
        preferences,
        storedKeys
    ) { listening, thinking, speaking, prefs, keys ->
        when {
            prefs.killSwitchActive -> OrbState.OFFLINE
            listening -> OrbState.LISTENING
            thinking -> OrbState.THINKING
            speaking -> OrbState.SPEAKING
            !brainRouter.isNetworkOnline() && !keys.hasAnyOnlineLlmKey() -> OrbState.OFFLINE
            else -> OrbState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OrbState.IDLE)

    fun isNetworkOnline(): Boolean = brainRouter.isNetworkOnline()

    fun isBatteryOptimizationIgnored(): Boolean {
        val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(app.packageName)
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun completeFirstRun(
        assistantName: String,
        ownerName: String,
        orbColor: OrbColorOption,
        mode: AssistantMode
    ) {
        viewModelScope.launch {
            repo.nameStore.completeFirstRun(assistantName, ownerName, orbColor, mode)
            val cleanName = assistantName.trim().ifBlank { "Bablu" }
            repo.insertMessage(
                ChatMessageEntity(
                    role = "assistant",
                    content = "Assalamu alaikum / Namaste ${ownerName.trim().ifBlank { "Boss" }}! Main $cleanName hoon. Bolo. Ho jayega.",
                    providerUsed = "System"
                )
            )
        }
    }

    fun startVoiceCapture() {
        stopGeminiLiveVoice()
        ttsManager.stopSpeaking()
        if (preferences.value.killSwitchActive) {
            _statusBanner.value = "Kill Switch ON hai. Automation resume karne ke liye Kill Switch off karein."
            return
        }
        val preferOffline = !brainRouter.isNetworkOnline() || preferences.value.offlineSttPreferred
        voiceRecognizer.startListening(preferences.value.languagePref, preferOffline = preferOffline) { transcript ->
            sendUserMessage(transcript, inputType = "voice")
        }
    }

    fun stopVoiceCapture() {
        voiceRecognizer.stopListening()
    }

    fun toggleGeminiLiveVoice() {
        if (_isGeminiLiveActive.value) {
            stopGeminiLiveVoice()
        } else {
            startGeminiLiveVoice()
        }
    }

    fun startGeminiLiveVoice() {
        if (preferences.value.killSwitchActive) {
            _statusBanner.value = "Kill Switch ON hai. Pehle Kill Switch off karein."
            return
        }
        if (!voiceRecognizer.hasRecordPermission()) {
            _statusBanner.value = "Gemini Live ke liye microphone permission allow karein."
            return
        }
        val key = ApiKeyClassifier.sanitizeKey(storedKeys.value.geminiKey)
        if (key.isBlank()) {
            _statusBanner.value = "Gemini Live ke liye Settings > Models & Keys mein Gemini API key save karein."
            return
        }
        if (!brainRouter.isNetworkOnline()) {
            _statusBanner.value = "Gemini Live ke liye internet connection zaroori hai."
            return
        }

        stopGeminiLiveVoice()
        voiceRecognizer.stopListening()
        ttsManager.stopSpeaking()

        val prefs = preferences.value
        val prompt = "Tum ${prefs.assistantName} ho. ${prefs.ownerName} se short, natural Hinglish me real-time baat karo."
        _isGeminiLiveActive.value = true
        _geminiLiveStatus.value = "Connecting Gemini Live..."

        val liveModel = liveOtaState.value.remoteModels.geminiLiveModel.ifBlank { "models/gemini-3.8-live" }
        val client = GeminiLiveClient(
            apiKey = key,
            voice = prefs.voicePersona.geminiVoice,
            systemPrompt = prompt,
            modelName = liveModel,
            onStatus = { status ->
                viewModelScope.launch {
                    _geminiLiveStatus.value = status
                    if (status.startsWith("Error:", ignoreCase = true) || status.startsWith("Band hua:", ignoreCase = true)) {
                        _isGeminiLiveActive.value = false
                        geminiLiveClient = null
                        if (status.startsWith("Error:", ignoreCase = true)) {
                            _statusBanner.value = "Gemini Live $status"
                        }
                    }
                }
            }
        )
        geminiLiveClient = client
        client.start()
    }

    fun stopGeminiLiveVoice() {
        geminiLiveClient?.stop()
        geminiLiveClient = null
        _isGeminiLiveActive.value = false
        _geminiLiveStatus.value = null
    }

    override fun onCleared() {
        stopGeminiLiveVoice()
        super.onCleared()
    }

    fun sendUserMessage(
        text: String,
        inputType: String = "text",
        attachmentUri: Uri? = null,
        attachmentName: String? = null
    ) {
        val clean = text.trim()
        if (clean.isBlank() && attachmentUri == null) return

        ttsManager.stopSpeaking()
        activeTurnJob?.cancel()
        activeTurnJob = viewModelScope.launch {
            val prefs = preferences.value
            val userDisplay = clean.ifBlank { "Attached: ${attachmentName ?: "file"}" }
            repo.insertMessage(
                ChatMessageEntity(
                    role = "user",
                    content = userDisplay,
                    attachmentUri = attachmentUri?.toString(),
                    attachmentName = attachmentName
                )
            )

            val lower = clean.lowercase()
            if (lower.contains("morning briefing") || lower.contains("briefing sunao") || lower == "briefing") {
                BriefingScheduler.triggerImmediateBriefing(app)
                _statusBanner.value = "Morning Briefing generate ho rahi hai..."
                return@launch
            }

            val matchedSkill = liveOtaManager.matchTriggerSkill(clean, liveOtaState.value.dynamicSkills)
            val promptForRouter = if (matchedSkill != null && matchedSkill.promptTemplate.isNotBlank()) {
                "$userDisplay\n\n[Run Live Dynamic Skill '${matchedSkill.title}': ${matchedSkill.promptTemplate}]"
            } else {
                userDisplay
            }

            if (matchedSkill != null && matchedSkill.terminalCommand.isNotBlank() && matchedSkill.promptTemplate.isBlank()) {
                terminalRunner.runSandboxedCommand(matchedSkill.terminalCommand)
                val msg = "Live skill '${matchedSkill.title}' terminal par run ho gaya (`${matchedSkill.terminalCommand}`)."
                _lastAssistantReply.value = msg
                repo.insertMessage(ChatMessageEntity(role = "assistant", content = msg, providerUsed = "Live Skill"))
                if (inputType == "voice" || prefs.activeMode != AssistantMode.SILENT) ttsManager.speak(msg)
                return@launch
            }

            val shouldSpeak = inputType == "voice" || prefs.activeMode != AssistantMode.SILENT
            val streamVoice = shouldSpeak && prefs.realtimeVoiceStreaming
            var spokenLength = 0

            _streamingReply.value = ""
            _isThinking.value = true
            val response = brainRouter.processUserTurn(
                userText = promptForRouter,
                inputType = inputType,
                monthlyTokensUsed = monthlyTokens.value,
                attachmentContext = attachmentName,
                attachmentUri = attachmentUri,
                onPartialText = { partialRaw ->
                    val display = extractReadableStreamingPreview(partialRaw)
                    if (display.isNotBlank()) {
                        _streamingReply.value = display
                        _lastAssistantReply.value = display
                        if (streamVoice && !partialRaw.trimStart().startsWith("{")) {
                            val remainder = display.substring(spokenLength.coerceAtMost(display.length))
                            val splitIdx = findSentenceBoundary(remainder)
                            if (splitIdx > 10) {
                                val sentence = remainder.substring(0, splitIdx).trim()
                                if (sentence.isNotBlank()) {
                                    ttsManager.enqueueRealtimeSentence(sentence)
                                    spokenLength += splitIdx
                                }
                            }
                        }
                    }
                }
            )
            _streamingReply.value = ""
            _isThinking.value = false

            if (!response.thresholdWarning.isNullOrBlank()) {
                _statusBanner.value = response.thresholdWarning
            }

            val toolCall = response.toolCall
            val turnTokens = response.inputTokens + response.outputTokens
            if (toolCall == null) {
                _lastAssistantReply.value = response.replyText
                repo.insertMessage(
                    ChatMessageEntity(
                        role = "assistant",
                        content = response.replyText,
                        providerUsed = response.providerUsed,
                        modelUsed = response.modelUsed.ifBlank { null },
                        tokensUsed = turnTokens
                    )
                )
                if (shouldSpeak) {
                    if (spokenLength > 0 && response.replyText.length > spokenLength) {
                        val tail = response.replyText.substring(spokenLength).trim()
                        if (tail.isNotBlank()) ttsManager.enqueueRealtimeSentence(tail)
                    } else if (spokenLength == 0) {
                        ttsManager.speak(response.replyText)
                    }
                }
                return@launch
            }

            val policyBlock = toolExecutor.checkPermissionPolicy(toolCall.tool, prefs)
            if (policyBlock != null) {
                _lastAssistantReply.value = policyBlock.message
                repo.insertMessage(
                    ChatMessageEntity(
                        role = "assistant",
                        content = policyBlock.message,
                        providerUsed = response.providerUsed,
                        modelUsed = response.modelUsed.ifBlank { null },
                        tokensUsed = turnTokens
                    )
                )
                repo.recordAudit(
                    toolCall.tool.key,
                    toolCall.args["target"] ?: "-",
                    policyBlock.message,
                    "denied",
                    prefs.speakerRole.key,
                    prefs.speakerName
                )
                if (inputType == "voice") ttsManager.speak(policyBlock.message)
                return@launch
            }

            val toolMode = if (toolCall.tool == ToolName.RUN_TERMINAL) {
                ToolPermissionMode.ASK
            } else {
                prefs.toolPermissions[toolCall.tool] ?: toolCall.tool.defaultPermission
            }

            if (toolMode == ToolPermissionMode.AUTO && toolCall.tool != ToolName.RUN_TERMINAL) {
                val execResult = toolExecutor.execute(toolCall.tool, toolCall.args, brainRouter.isNetworkOnline())
                _lastAssistantReply.value = execResult.message
                repo.insertMessage(
                    ChatMessageEntity(
                        role = "assistant",
                        content = execResult.message,
                        toolName = toolCall.tool.key,
                        toolArgsJson = JSONObject(toolCall.args).toString(),
                        toolPromptText = toolCall.confirmText,
                        toolStatus = if (execResult.success) "executed" else "failed",
                        providerUsed = response.providerUsed,
                        modelUsed = response.modelUsed.ifBlank { null },
                        tokensUsed = turnTokens
                    )
                )
                if (inputType == "voice") ttsManager.speak(execResult.message)
            } else {
                // ASK confirmation card
                _lastAssistantReply.value = toolCall.confirmText
                repo.insertMessage(
                    ChatMessageEntity(
                        role = "assistant",
                        content = response.replyText,
                        toolName = toolCall.tool.key,
                        toolArgsJson = JSONObject(toolCall.args).toString(),
                        toolPromptText = toolCall.confirmText,
                        toolStatus = "pending",
                        providerUsed = response.providerUsed,
                        modelUsed = response.modelUsed.ifBlank { null },
                        tokensUsed = turnTokens
                    )
                )
                if (inputType == "voice") ttsManager.speak(toolCall.confirmText)
            }
        }
    }

    fun confirmToolAction(message: ChatMessageEntity, activity: FragmentActivity?) {
        val tool = message.toolName?.let { ToolName.fromKey(it) } ?: return
        val args = parseArgsJson(message.toolArgsJson)

        if (tool == ToolName.RUN_TERMINAL) {
            val cmd = args["command"].orEmpty()
            if (activity != null) {
                BiometricGate.authenticate(
                    activity = activity,
                    title = "Confirm Terminal Command",
                    subtitle = cmd,
                    onSuccess = {
                        viewModelScope.launch {
                            terminalRunner.runSandboxedCommand(cmd)
                            repo.updateToolStatus(message.id, "executed", "Terminal command dispatched: $cmd")
                        }
                    },
                    onError = { err -> _statusBanner.value = "Auth cancelled: $err" }
                )
            }
            return
        }

        viewModelScope.launch {
            val result = toolExecutor.execute(tool, args, brainRouter.isNetworkOnline())
            val nextStatus = if (result.success) "executed" else "failed"
            repo.updateToolStatus(message.id, nextStatus, result.message)
            _lastAssistantReply.value = result.message
            ttsManager.speak(result.message)
        }
    }

    fun cancelToolAction(message: ChatMessageEntity) {
        viewModelScope.launch {
            val prefs = preferences.value
            repo.updateToolStatus(message.id, "cancelled", "Cancelled by ${prefs.speakerName}.")
            repo.recordAudit(
                action = message.toolName ?: "tool",
                target = "-",
                details = "Cancelled from confirmation card",
                status = "cancelled",
                speakerRole = prefs.speakerRole.key,
                speakerName = prefs.speakerName
            )
        }
    }

    fun toggleKillSwitch() {
        viewModelScope.launch {
            val next = !preferences.value.killSwitchActive
            repo.nameStore.setKillSwitch(next)
            if (next) {
                activeTurnJob?.cancel()
                _isThinking.value = false
                stopGeminiLiveVoice()
                voiceRecognizer.stopListening()
                ttsManager.stopSpeaking()
                terminalRunner.stopActiveProcess()
                BabluMicService.stop(app)
                _statusBanner.value = "Kill Switch ON: Sab automation aur voice processes band kar diye gaye."
            } else {
                _statusBanner.value = "Kill Switch OFF: ${preferences.value.assistantName} phir se ready hai."
            }
            repo.recordAudit(
                action = "kill_switch",
                target = if (next) "ON" else "OFF",
                details = if (next) "All automation stopped immediately" else "Automation resumed",
                status = "success",
                speakerRole = preferences.value.speakerRole.key,
                speakerName = preferences.value.speakerName
            )
        }
    }

    fun toggleWakeWord(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && preferences.value.killSwitchActive) {
                repo.nameStore.setKillSwitch(false)
            }
            repo.nameStore.setWakeWordEnabled(enabled)
            if (enabled) {
                BabluMicService.start(app)
            } else {
                BabluMicService.stop(app)
            }
        }
    }

    fun setMode(mode: AssistantMode) {
        viewModelScope.launch {
            if (mode == AssistantMode.SILENT) ttsManager.stopSpeaking()
            repo.nameStore.setMode(mode)
        }
    }

    fun setFrankUnlocked(unlocked: Boolean) {
        viewModelScope.launch { repo.nameStore.setFrankUnlocked(unlocked) }
    }

    fun setLocationMode(mode: LocationMode) {
        viewModelScope.launch { repo.nameStore.setLocationMode(mode) }
    }

    fun setSpeaker(role: SpeakerRole, name: String) {
        viewModelScope.launch { repo.nameStore.setSpeaker(role, name) }
    }

    fun setLanguagePref(pref: LanguagePref) {
        viewModelScope.launch { repo.nameStore.setLanguagePref(pref) }
    }

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch { repo.nameStore.setDarkTheme(dark) }
    }

    fun savePersonalization(
        assistantName: String,
        ownerName: String,
        wakePhrase: String,
        orbColor: OrbColorOption,
        launcherPreset: LauncherAliasPreset
    ) {
        viewModelScope.launch {
            repo.nameStore.updatePersonalization(assistantName, ownerName, wakePhrase, orbColor)
            if (launcherPreset != preferences.value.launcherAlias) {
                repo.nameStore.setLauncherAlias(launcherPreset)
            }
            _statusBanner.value = "Settings saved for ${assistantName.ifBlank { "Bablu" }}!"
        }
    }

    fun saveProviderConfig(
        active: ProviderType,
        fallback: ProviderType,
        geminiModel: String,
        openAiModel: String,
        claudeModel: String,
        customModel: String,
        keys: StoredKeysSnapshot,
        monthlyLimit: Long,
        autoOffline: Boolean,
        runLiveTest: Boolean = false
    ) {
        viewModelScope.launch {
            val normalized = ApiKeyClassifier.normalizeForSave(
                active = active,
                fallback = fallback,
                geminiModel = geminiModel,
                openAiModel = openAiModel,
                claudeModel = claudeModel,
                customModel = customModel,
                rawKeys = keys
            )
            runCatching {
                repo.keyVault.saveAllKeys(normalized.keys)
            }.onFailure { err ->
                _statusBanner.value = "Keystore save error: ${err.localizedMessage ?: "Encryption failed"}"
                return@launch
            }

            repo.nameStore.setProviders(
                active = normalized.activeProvider,
                fallback = normalized.fallbackProvider,
                geminiModel = normalized.geminiModel,
                openAiModel = normalized.openAiModel,
                claudeModel = normalized.claudeModel,
                customModel = normalized.customModel
            )
            repo.nameStore.setTokenBudget(monthlyLimit, autoOffline)
            _apiProbeResult.value = null

            val activeLabel = normalized.detectedLabel ?: normalized.activeProvider.label
            _statusBanner.value = when {
                !normalized.keys.hasAnyOnlineLlmKey() -> "Saved keys clear kar di gayin."
                normalized.detectedLabel != null -> "${normalized.detectedLabel} key auto-detect aur save ho gayi!"
                normalized.activeProvider != active -> "${active.label} missing tha, isliye $activeLabel active set kar diya."
                else -> "API keys encrypted & saved ($activeLabel active)."
            }

            if (runLiveTest) {
                runLiveApiProbeInline()
            }
        }
    }

    fun runLiveApiProbeInline(notifyBanner: Boolean = false) {
        viewModelScope.launch {
            _isProbingApi.value = true
            _apiProbeResult.value = null
            if (notifyBanner) {
                _statusBanner.value = "Active API probe chal raha hai..."
            }
            val res = brainRouter.runLiveApiProbe()
            _isProbingApi.value = false
            val formatted = res.fold(
                onSuccess = { t ->
                    "[PASS] ${t.providerLabel} (${t.modelName}) LIVE (${t.latencyMs}ms • ${t.inputTokens + t.outputTokens} tok)\nReply: ${t.replyPreview}"
                },
                onFailure = { err ->
                    "[FAIL] ${err.message ?: "API test fail hua."}"
                }
            )
            _apiProbeResult.value = formatted
            if (notifyBanner) {
                _statusBanner.value = formatted.lineSequence().firstOrNull() ?: formatted
            }
        }
    }

    fun runLiveApiProbeToBanner() {
        runLiveApiProbeInline(notifyBanner = true)
    }

    fun clearApiProbeResult() {
        _apiProbeResult.value = null
    }

    fun saveTtsConfig(
        engine: TtsEngine,
        rate: Float,
        persona: VoicePersona? = null,
        realtimeStreaming: Boolean? = null
    ) {
        viewModelScope.launch {
            repo.nameStore.setTtsConfig(engine, rate, persona, realtimeStreaming)
        }
    }

    fun testHindiVoice() {
        val prefs = preferences.value
        val sample = "Namaste ${prefs.ownerName}, main ${prefs.assistantName} hoon. Real-time neural voice ready hai, bolo kya madad karun?"
        ttsManager.speak(sample, overrideSilentCheck = true)
    }

    fun syncLiveOtaNow(
        manifestUrl: String,
        releaseUrl: String,
        autoSync: Boolean,
        githubToken: String? = null
    ) {
        viewModelScope.launch {
            _isSyncingOta.value = true
            val resolvedToken = if (githubToken != null) {
                val curKeys = repo.keyVault.getSnapshot()
                val cleanedToken = com.example.brain.ApiKeyClassifier.sanitizeKey(githubToken)
                if (cleanedToken != curKeys.githubToken) {
                    repo.keyVault.saveAllKeys(curKeys.copy(githubToken = cleanedToken))
                }
                cleanedToken
            } else {
                repo.keyVault.getSnapshot().githubToken
            }
            liveOtaManager.saveUrlsAndAutoSync(manifestUrl, releaseUrl, autoSync)
            val res = liveOtaManager.syncNow(manifestUrl, releaseUrl, resolvedToken)
            _isSyncingOta.value = false
            res.onSuccess { msg ->
                _updateDialogDismissed.value = false
                _statusBanner.value = "Live Sync: $msg"
            }.onFailure { err ->
                _statusBanner.value = "Sync failed: ${err.message ?: "URL check karein"}"
            }
        }
    }

    fun pushLiveConfigToGitHub(repoOrManifestInput: String, githubToken: String) {
        viewModelScope.launch {
            _isSyncingOta.value = true
            val cleanedToken = com.example.brain.ApiKeyClassifier.sanitizeKey(githubToken)
            val curKeys = repo.keyVault.getSnapshot()
            if (cleanedToken != curKeys.githubToken && cleanedToken.isNotBlank()) {
                repo.keyVault.saveAllKeys(curKeys.copy(githubToken = cleanedToken))
            }
            val effectiveToken = cleanedToken.ifBlank { curKeys.githubToken }
            val res = liveOtaManager.pushLiveConfigToGitHub(repoOrManifestInput, effectiveToken)
            _isSyncingOta.value = false
            res.onSuccess { msg ->
                _statusBanner.value = msg
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "GitHub push failed"
            }
        }
    }

    fun saveLivePromptAddendum(text: String) {
        viewModelScope.launch {
            liveOtaManager.setLivePromptAddendum(text)
            _statusBanner.value = "Live prompt instructions updated — next reply se turant active!"
        }
    }

    fun upsertLiveSkill(skill: DynamicOtaSkill) {
        viewModelScope.launch {
            liveOtaManager.upsertLocalSkill(skill)
            _statusBanner.value = "Live skill '${skill.title}' saved & active."
        }
    }

    fun deleteLiveSkill(id: String) {
        viewModelScope.launch {
            liveOtaManager.deleteSkill(id)
        }
    }

    fun openUpdateDownload(url: String) {
        if (!liveOtaManager.openReleaseDownloadUrl(url)) {
            _statusBanner.value = "Valid https:// update URL configure karein."
        }
    }

    fun dismissUpdateDialog() {
        _updateDialogDismissed.value = true
    }

    fun resetUpdateDialogDismissed() {
        _updateDialogDismissed.value = false
    }

    private fun findSentenceBoundary(text: String): Int {
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\u0964' || ch == '\n') {
                return i + 1
            }
        }
        return -1
    }

    fun setToolPermission(tool: ToolName, mode: ToolPermissionMode) {
        viewModelScope.launch { repo.nameStore.setToolPermission(tool, mode) }
    }

    fun upsertRule(rule: LocationRuleEntity) {
        viewModelScope.launch {
            repo.upsertRule(rule)
            if (rule.isActive) {
                geofenceManager.applyRuleActions(rule, "Manual Rule Toggle")
            }
        }
    }

    fun deleteLocationRule(id: String) {
        viewModelScope.launch {
            repo.deleteRule(id)
            _statusBanner.value = "Rule removed."
        }
    }

    fun duplicateLocationRule(rule: LocationRuleEntity) {
        viewModelScope.launch {
            val copyRule = rule.copy(
                id = "custom_${java.util.UUID.randomUUID().toString().take(6)}",
                name = "${rule.name} Copy",
                isActive = false
            )
            repo.upsertRule(copyRule)
            _statusBanner.value = "'${copyRule.name}' created."
        }
    }

    fun deleteChatMessage(id: Long) {
        viewModelScope.launch {
            repo.deleteMessage(id)
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        _statusBanner.value = "$label copied."
    }

    fun shareText(title: String, body: String) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(send, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(chooser)
        }.onFailure {
            _statusBanner.value = "Share sheet open nahi ho paya."
        }
    }

    fun exportChatTranscript() {
        val list = messages.value
        if (list.isEmpty()) {
            _statusBanner.value = "Export karne ke liye koi chat messages nahi hain."
            return
        }
        val body = buildString {
            appendLine("=== ${preferences.value.assistantName} Chat Transcript ===")
            list.forEach { msg ->
                val who = if (msg.role == "user") preferences.value.speakerName else preferences.value.assistantName
                val meta = if (!msg.providerUsed.isNullOrBlank()) " [${msg.providerUsed}${if (msg.tokensUsed > 0) " • ${msg.tokensUsed} tok" else ""}]" else ""
                appendLine("$who$meta: ${msg.content}")
            }
        }
        shareText("${preferences.value.assistantName} Chat Transcript", body)
    }

    fun exportUsageReport() {
        val body = buildString {
            appendLine("=== ${preferences.value.assistantName} API Token & Cost Report ===")
            appendLine("Month Total: ${monthlyTokens.value} / ${preferences.value.monthlyTokenLimit} tokens")
            appendLine("Est. Cost: $${String.format("%.4f", monthlyCostUsd.value)} (₹${String.format("%.2f", monthlyCostUsd.value * 84.0)})")
            appendLine()
            appendLine("Per-API & Model Breakdown:")
            modelBreakdown.value.forEach { m ->
                appendLine("- ${m.provider} (${m.model}): ${m.callCount} calls | in=${m.inputTokens} out=${m.outputTokens} total=${m.totalTokens} | $${String.format("%.4f", m.totalUsd)}")
            }
        }
        shareText("${preferences.value.assistantName} Token Report", body)
    }

    fun applyRuleNow(rule: LocationRuleEntity) {
        viewModelScope.launch {
            rules.value.forEach { other ->
                val active = other.id == rule.id
                if (other.isActive != active) {
                    repo.upsertRule(other.copy(isActive = active))
                }
            }
            val updated = rule.copy(isActive = true)
            repo.upsertRule(updated)
            geofenceManager.applyRuleActions(updated, "Rules Tab Apply")
            _statusBanner.value = "${rule.name} rule applied (mode: ${rule.modeKey})."
        }
    }

    fun syncGeofences() {
        viewModelScope.launch {
            val res = geofenceManager.syncGeofences(rules.value)
            res.onSuccess { msg ->
                _statusBanner.value = msg
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "Geofence sync failed"
            }
        }
    }

    fun isNotificationListenerEnabled(): Boolean = BabluNotificationListenerService.isEnabled(app)

    fun isCallScreeningRoleHeld(): Boolean = BabluCallScreeningService.isCallScreeningRoleHeld(app)

    fun getCallScreeningRoleIntent(): Intent? = BabluCallScreeningService.createRequestRoleIntent(app)

    fun openNotificationListenerSettings() {
        runCatching { app.startActivity(BabluNotificationListenerService.openSettingsIntent()) }
    }

    fun addFamilyMember(name: String, role: SpeakerRole, relation: String) {
        viewModelScope.launch {
            repo.addFamilyMember(
                FamilyMemberEntity(
                    name = name.trim(),
                    roleKey = role.key,
                    relation = relation.trim().ifBlank { role.label }
                )
            )
        }
    }

    fun deleteFamilyMember(id: Long) {
        viewModelScope.launch { repo.deleteFamilyMember(id) }
    }

    fun clearHistoryAndLogs() {
        viewModelScope.launch {
            repo.clearChat()
            repo.clearUsageAndAudit()
            _statusBanner.value = "Chat, token logs aur audit history clear ho gayi."
        }
    }

    fun inspectRepoUrl(url: String) {
        viewModelScope.launch {
            _isInspectingRepo.value = true
            val res = terminalRunner.inspectGitHubRepo(url)
            _isInspectingRepo.value = false
            res.onSuccess { plan ->
                _repoInstallPlan.value = plan
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "Repo inspect failed"
            }
        }
    }

    fun clearRepoPlan() {
        _repoInstallPlan.value = null
    }

    fun executeTerminalWithSafetyGate(
        command: String,
        useTermuxBridge: Boolean,
        activity: FragmentActivity?
    ) {
        if (preferences.value.speakerRole != SpeakerRole.OWNER) {
            _statusBanner.value = "Developer Terminal sirf Owner ke liye hai."
            return
        }
        val needsPin = terminalRunner.requiresElevatedPin(command)
        if (needsPin && activity != null) {
            BiometricGate.authenticate(
                activity = activity,
                title = "Authorize Terminal Action",
                subtitle = "Confirm install/delete/download: $command",
                onSuccess = { terminalRunner.runSandboxedCommand(command, useTermuxBridge) },
                onError = { err -> _statusBanner.value = "Auth failed: $err" }
            )
        } else {
            terminalRunner.runSandboxedCommand(command, useTermuxBridge)
        }
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(intent) }
    }

    fun openAppDetailsSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", app.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(intent) }
    }

    fun openDndAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(intent) }
    }

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${app.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(intent) }
    }

    // ---- Phase 3: SAF Files, Morning Briefing, WhatsApp Accessibility, Offline STT, Home-Server Video Skill ----

    fun saveSafFolder(treeUri: Uri) {
        viewModelScope.launch {
            safFileAssistant.persistFolderAccess(treeUri)
            repo.nameStore.setSafFolderUri(treeUri.toString())
            _safResults.value = safFileAssistant.searchFolder(treeUri, "")
            _statusBanner.value = "SAF folder indexed (${_safResults.value.size} items found)."
        }
    }

    fun searchSafFiles(query: String) {
        viewModelScope.launch {
            val uriStr = preferences.value.safFolderUri
            if (uriStr.isBlank()) {
                _safResults.value = emptyList()
                _statusBanner.value = "Pehle ek folder select karein (zero-permission SAF)."
                return@launch
            }
            _safResults.value = safFileAssistant.searchFolder(Uri.parse(uriStr), query)
        }
    }

    fun summarizeSafItem(item: IndexedSafItem) {
        viewModelScope.launch {
            val summary = safFileAssistant.summarizeUriOffline(item.uri)
            repo.insertMessage(
                ChatMessageEntity(
                    role = "assistant",
                    content = summary,
                    providerUsed = "Local SAF Summary"
                )
            )
            _lastAssistantReply.value = summary
            if (preferences.value.activeMode != AssistantMode.SILENT) {
                ttsManager.speak(summary)
            }
        }
    }

    fun shareSafItem(item: IndexedSafItem) {
        val ok = safFileAssistant.shareUri(item.uri, item.mimeType, "Share ${item.name}")
        if (!ok) _statusBanner.value = "File share chooser open nahi ho paya."
    }

    fun updateBriefingSchedule(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            repo.nameStore.setBriefingSchedule(enabled, hour, minute)
            BriefingScheduler.scheduleDailyBriefing(app, hour, minute, enabled && !preferences.value.killSwitchActive)
            _statusBanner.value = if (enabled) {
                "Daily Morning Briefing set for ${String.format("%02d:%02d", hour, minute)}."
            } else {
                "Morning Briefing paused."
            }
        }
    }

    fun runBriefingNow() {
        BriefingScheduler.triggerImmediateBriefing(app)
        _statusBanner.value = "Morning Briefing chalayi ja rahi hai..."
    }

    fun upsertScheduledTask(task: ScheduledTaskEntity) {
        viewModelScope.launch { repo.upsertScheduledTask(task) }
    }

    fun deleteScheduledTask(id: Long) {
        viewModelScope.launch { repo.deleteScheduledTask(id) }
    }

    fun setWhatsappAutoSend(enabled: Boolean) {
        viewModelScope.launch { repo.nameStore.setWhatsappAutoSend(enabled) }
    }

    fun setOfflineSttPreferred(preferred: Boolean) {
        viewModelScope.launch { repo.nameStore.setOfflineSttPreferred(preferred) }
    }

    fun isWhatsappAccessibilityEnabled(): Boolean = WhatsAppAccessibilityBridge.isServiceEnabled(app)

    fun openAccessibilitySettings() {
        runCatching { app.startActivity(WhatsAppAccessibilityBridge.openAccessibilitySettingsIntent()) }
    }

    fun runHomeServerVideoBreakdown(videoUrl: String) {
        runVideoBreakdownHybrid(videoUrl, null, "")
    }

    fun inspectLocalVideoUri(uri: Uri) {
        viewModelScope.launch {
            _localVideoInfo.value = homeServerSkills.extractLocalVideoMetadata(app, uri)
        }
    }

    fun runVideoBreakdownHybrid(videoUrl: String, localVideoUri: Uri?, notes: String = "") {
        viewModelScope.launch {
            _isRunningVideoBreakdown.value = true
            _videoBreakdownResult.value = null
            if (localVideoUri != null && _localVideoInfo.value == null) {
                _localVideoInfo.value = homeServerSkills.extractLocalVideoMetadata(app, localVideoUri)
            }
            val res = homeServerSkills.analyzeVideoHybrid(app, videoUrl, localVideoUri, notes, brainRouter)
            _isRunningVideoBreakdown.value = false
            res.onSuccess { summary ->
                _videoBreakdownResult.value = summary
                repo.recordAudit(
                    action = "home_server_video",
                    target = videoUrl.ifBlank { _localVideoInfo.value?.displayName ?: "local_video" }.take(64),
                    details = summary.take(120),
                    status = "success",
                    speakerRole = preferences.value.speakerRole.key,
                    speakerName = preferences.value.speakerName
                )
            }.onFailure { err ->
                _videoBreakdownResult.value = err.message ?: "Video breakdown failed"
                repo.recordAudit(
                    action = "home_server_video",
                    target = videoUrl.take(64),
                    details = err.message ?: "failed",
                    status = "failed",
                    speakerRole = preferences.value.speakerRole.key,
                    speakerName = preferences.value.speakerName
                )
            }
        }
    }

    fun sendTerminalStdin(input: String) {
        if (input.isNotBlank()) terminalRunner.sendInput(input)
    }

    fun suggestTerminalCommand(naturalQuery: String, useAi: Boolean = false) {
        val offlineSuggestion = CommandCatalog.suggestFromNaturalLanguageOffline(naturalQuery)
        _nlCommandSuggestion.value = offlineSuggestion
        if (!useAi || naturalQuery.isBlank()) return

        viewModelScope.launch {
            _isSuggestingCommand.value = true
            val sys = """
Convert the user's Hinglish/English request into ONE safe non-root command for Bablu Terminal.
Built-in commands: jarvis doctor, jarvis skills, jarvis stats, jarvis ask <q>, rea apps, rea inspect <name>, rea repo <url>, rea analyze <txt>, rea-video <url>, ecc security, ecc plan <txt>, ecc review <txt>, ecc tdd <txt>, sysinfo, meminfo, battery, netcheck, files, ls -la, pwd, ping -c 3 8.8.8.8.
Reply in strict JSON only: {"command":"...","explanation":"1 short Hinglish sentence"}
            """.trimIndent()
            val res = brainRouter.runUtilityPrompt(sys, naturalQuery)
            _isSuggestingCommand.value = false
            res.onSuccess { (provider, raw) ->
                val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                runCatching {
                    val obj = JSONObject(cleaned)
                    val cmd = obj.optString("command", "").trim()
                    val exp = obj.optString("explanation", "").trim()
                    if (cmd.isNotBlank()) {
                        _nlCommandSuggestion.value = NaturalLanguageCommandSuggestion(
                            command = cmd,
                            explanation = exp.ifBlank { offlineSuggestion.explanation },
                            source = provider
                        )
                    }
                }
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "AI suggestion failed"
            }
        }
    }

    fun refreshInstalledApps(query: String = "") {
        viewModelScope.launch {
            _installedApps.value = reaEccEngine.inspectInstalledApps(query)
        }
    }

    fun selectInstalledApp(appInfo: InstalledAppInfo) {
        _selectedAppInfo.value = appInfo
        _reaAiResult.value = null
    }

    fun explainSelectedAppWithRea(appInfo: InstalledAppInfo) {
        viewModelScope.launch {
            _isRunningReaAi.value = true
            val payload = """
App: ${appInfo.label} (${appInfo.packageName})
Version: ${appInfo.versionName}, targetSdk: ${appInfo.targetSdk}, APK Size: ${String.format("%.2f", appInfo.apkSizeMb)} MB
Total Permissions: ${appInfo.totalPermissions}
Sensitive Permissions: ${appInfo.dangerousPermissions.joinToString(", ").ifBlank { "None" }}
            """.trimIndent()
            val res = reaEccEngine.runLlmSkill(
                skillName = "REA App Audit",
                systemInstruction = "You are morluto/rea Android security & permission analyst. Explain in plain Hinglish whether these permissions match the app's purpose and any privacy tips (max 5 bullet points).",
                userPayload = payload
            )
            _isRunningReaAi.value = false
            _reaAiResult.value = res.getOrElse { it.message ?: "REA analysis failed" }
        }
    }

    fun inspectGitHubRepoFull(url: String) {
        viewModelScope.launch {
            _isInspectingRepo.value = true
            val ghToken = repo.keyVault.getSnapshot().githubToken
            val planRes = terminalRunner.inspectGitHubRepo(url)
            val snapRes = reaEccEngine.inspectGitHubRepoLive(url, ghToken)
            _isInspectingRepo.value = false
            planRes.onSuccess { _repoInstallPlan.value = it }
                .onFailure { _statusBanner.value = it.message ?: "Repo inspect failed" }
            snapRes.onSuccess { _githubRepoSnapshot.value = it }
                .onFailure { _statusBanner.value = it.message ?: "GitHub inspect failed" }
        }
    }

    fun runEccWorkflow(workflowKey: String, input: String) {
        viewModelScope.launch {
            _isRunningEcc.value = true
            _eccResult.value = null
            when (workflowKey) {
                "apitest" -> {
                    val res = brainRouter.runLiveApiProbe()
                    _eccResult.value = res.fold(
                        onSuccess = { t ->
                            "[PASS] ${t.providerLabel} (${t.modelName}) LIVE in ${t.latencyMs}ms\nTokens: ${t.inputTokens} in / ${t.outputTokens} out\nReply: ${t.replyPreview}"
                        },
                        onFailure = { err ->
                            "[FAIL] ${err.message ?: "Live API probe failed"}"
                        }
                    )
                    _isRunningEcc.value = false
                }
                "doctor" -> {
                    val prefs = preferences.value
                    val keys = storedKeys.value
                    val hasMic = voiceRecognizer.hasRecordPermission()
                    _eccResult.value = reaEccEngine.buildJarvisDoctorReport(
                        prefs = prefs,
                        keys = keys,
                        isOnline = isNetworkOnline(),
                        hasMicPerm = hasMic,
                        isBatteryIgnored = isBatteryOptimizationIgnored(),
                        isTermuxInstalled = terminalRunner.isTermuxInstalled()
                    )
                    _isRunningEcc.value = false
                }
                "security" -> {
                    _eccResult.value = reaEccEngine.buildEccSecurityReport(
                        prefs = preferences.value,
                        keys = storedKeys.value,
                        isWhatsappAccessibilityEnabled = isWhatsappAccessibilityEnabled(),
                        isNotificationListenerEnabled = isNotificationListenerEnabled(),
                        isCallScreeningEnabled = isCallScreeningRoleHeld()
                    )
                    _isRunningEcc.value = false
                }
                "plan" -> {
                    val res = reaEccEngine.runLlmSkill(
                        skillName = "ECC /plan",
                        systemInstruction = "You are affaan-m/ECC planner. Output a clear step-by-step plan: Architecture, Files/Modules, Edge Cases, and Verification checks.",
                        userPayload = input.ifBlank { "Plan a new voice automation skill for Bablu" }
                    )
                    _eccResult.value = res.getOrElse { it.message ?: "ECC /plan failed" }
                    _isRunningEcc.value = false
                }
                "review" -> {
                    val res = reaEccEngine.runLlmSkill(
                        skillName = "ECC /code-review",
                        systemInstruction = "You are affaan-m/ECC code & security reviewer. Flag bugs, security flaws, memory leaks, and clean fixes.",
                        userPayload = input.ifBlank { "Review my Android app safety & permissions config" }
                    )
                    _eccResult.value = res.getOrElse { it.message ?: "ECC /code-review failed" }
                    _isRunningEcc.value = false
                }
                "tdd" -> {
                    val res = reaEccEngine.runLlmSkill(
                        skillName = "ECC /tdd",
                        systemInstruction = "You are affaan-m/ECC TDD strategist. Provide concrete unit tests, edge cases, and verification steps.",
                        userPayload = input.ifBlank { "Write TDD test cases for BrainRouter fallback" }
                    )
                    _eccResult.value = res.getOrElse { it.message ?: "ECC /tdd failed" }
                    _isRunningEcc.value = false
                }
                else -> _isRunningEcc.value = false
            }
        }
    }

    private fun extractReadableStreamingPreview(raw: String): String {
        val trimmed = raw.trimStart()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("```")) return raw
        val match = Regex("\"reply\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)").find(trimmed)
        if (match != null) {
            return match.groupValues[1]
                .replace("\\n", "\n")
                .replace("\\\"", "\"")
        }
        return ""
    }

    private fun parseArgsJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k, "")
            }
            map
        }.getOrDefault(emptyMap())
    }
}
