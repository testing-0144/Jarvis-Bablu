package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelsAndKeysSection(
    prefs: AssistantPreferences,
    storedKeys: StoredKeysSnapshot,
    isProbingApi: Boolean,
    apiProbeResult: String?,
    isRunningVideoBreakdown: Boolean,
    videoBreakdownResult: String?,
    onSave: (
        active: ProviderType,
        fallback: ProviderType,
        geminiModel: String,
        openAiModel: String,
        claudeModel: String,
        customModel: String,
        keys: StoredKeysSnapshot,
        monthlyLimit: Long,
        autoOffline: Boolean,
        runLiveTest: Boolean
    ) -> Unit,
    onTestActiveApi: () -> Unit,
    onRunVideoBreakdown: (String) -> Unit
) {
    val ext = LocalBabluColors.current
    val clipboard = LocalClipboardManager.current
    val hasBuildSecret = remember { com.example.data.local.ApiKeyVault.buildInjectedGeminiKey().isNotBlank() }
    var active by remember(prefs.activeProvider) { mutableStateOf(prefs.activeProvider) }
    var fallback by remember(prefs.fallbackProvider) { mutableStateOf(prefs.fallbackProvider) }
    var geminiModel by remember(prefs.geminiModel) { mutableStateOf(prefs.geminiModel) }
    var openAiModel by remember(prefs.openAiModel) { mutableStateOf(prefs.openAiModel) }
    var claudeModel by remember(prefs.claudeModel) { mutableStateOf(prefs.claudeModel) }
    var customModel by remember(prefs.customModel) { mutableStateOf(prefs.customModel) }

    var geminiKey by remember(storedKeys.geminiKey) { mutableStateOf(storedKeys.geminiKey) }
    var openAiKey by remember(storedKeys.openAiKey) { mutableStateOf(storedKeys.openAiKey) }
    var claudeKey by remember(storedKeys.claudeKey) { mutableStateOf(storedKeys.claudeKey) }
    var customUrl by remember(storedKeys.customBaseUrl) { mutableStateOf(storedKeys.customBaseUrl) }
    var customKey by remember(storedKeys.customApiKey) { mutableStateOf(storedKeys.customApiKey) }
    var elevenKey by remember(storedKeys.elevenLabsKey) { mutableStateOf(storedKeys.elevenLabsKey) }
    var googleTtsKey by remember(storedKeys.googleCloudTtsKey) { mutableStateOf(storedKeys.googleCloudTtsKey) }
    var showKeys by remember { mutableStateOf(false) }

    var universalKeyInput by remember { mutableStateOf("") }
    var selectedPresetId by remember { mutableStateOf<String?>(null) }
    var quickValidationError by remember { mutableStateOf<String?>(null) }

    var limitText by remember(prefs.monthlyTokenLimit) { mutableStateOf(prefs.monthlyTokenLimit.toString()) }
    var autoOffline by remember(prefs.autoOfflineAtLimit) { mutableStateOf(prefs.autoOfflineAtLimit) }
    var videoUrlInput by remember { mutableStateOf("") }

    val vis = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
    val sanitizedQuick = remember(universalKeyInput) {
        com.example.brain.ApiKeyClassifier.sanitizeKey(universalKeyInput)
    }
    val detectedFromQuick = remember(sanitizedQuick) {
        com.example.brain.ApiKeyClassifier.detect(sanitizedQuick)
    }

    fun applyQuickKeyToDrafts(): NormalizedSaveDraft {
        val cleanQuick = sanitizedQuick
        val preset = com.example.brain.ApiKeyClassifier.presets.firstOrNull { it.id == selectedPresetId }
        var nextGem = geminiKey
        var nextOai = openAiKey
        var nextCld = claudeKey
        var nextUrl = customUrl
        var nextCus = customKey
        var nextGemMod = geminiModel
        var nextOaiMod = openAiModel
        var nextCldMod = claudeModel
        var nextCusMod = customModel
        var nextActive = active

        if (cleanQuick.isNotBlank()) {
            when {
                preset != null -> {
                    when (preset.providerType) {
                        ProviderType.GEMINI -> {
                            nextGem = cleanQuick
                            nextGemMod = preset.defaultModel
                            nextActive = ProviderType.GEMINI
                        }
                        ProviderType.OPENAI -> {
                            nextOai = cleanQuick
                            nextOaiMod = preset.defaultModel
                            nextActive = ProviderType.OPENAI
                        }
                        ProviderType.CLAUDE -> {
                            nextCld = cleanQuick
                            nextCldMod = preset.defaultModel
                            nextActive = ProviderType.CLAUDE
                        }
                        ProviderType.CUSTOM -> {
                            nextUrl = preset.baseUrl
                            nextCus = cleanQuick
                            nextCusMod = preset.defaultModel
                            nextActive = ProviderType.CUSTOM
                        }
                    }
                }
                detectedFromQuick != null -> {
                    when (detectedFromQuick.providerType) {
                        ProviderType.GEMINI -> {
                            nextGem = cleanQuick
                            nextActive = ProviderType.GEMINI
                        }
                        ProviderType.OPENAI -> {
                            nextOai = cleanQuick
                            nextActive = ProviderType.OPENAI
                        }
                        ProviderType.CLAUDE -> {
                            nextCld = cleanQuick
                            nextActive = ProviderType.CLAUDE
                        }
                        ProviderType.CUSTOM -> {
                            nextUrl = detectedFromQuick.defaultBaseUrl
                            nextCus = cleanQuick
                            if (nextCusMod.isBlank() || nextCusMod == ProviderType.CUSTOM.defaultModel) {
                                nextCusMod = detectedFromQuick.defaultModel
                            }
                            nextActive = ProviderType.CUSTOM
                        }
                    }
                }
                else -> {
                    when (active) {
                        ProviderType.GEMINI -> nextGem = cleanQuick
                        ProviderType.OPENAI -> nextOai = cleanQuick
                        ProviderType.CLAUDE -> nextCld = cleanQuick
                        ProviderType.CUSTOM -> nextCus = cleanQuick
                    }
                }
            }
            geminiKey = nextGem
            openAiKey = nextOai
            claudeKey = nextCld
            customUrl = nextUrl
            customKey = nextCus
            geminiModel = nextGemMod
            openAiModel = nextOaiMod
            claudeModel = nextCldMod
            customModel = nextCusMod
            active = nextActive
        }

        return NormalizedSaveDraft(
            active = nextActive,
            fallback = fallback,
            geminiModel = nextGemMod,
            openAiModel = nextOaiMod,
            claudeModel = nextCldMod,
            customModel = nextCusMod,
            keys = StoredKeysSnapshot(
                geminiKey = nextGem,
                openAiKey = nextOai,
                claudeKey = nextCld,
                customBaseUrl = nextUrl,
                customApiKey = nextCus,
                elevenLabsKey = elevenKey,
                googleCloudTtsKey = googleTtsKey,
                githubToken = storedKeys.githubToken
            )
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Universal Quick API Key Card — Works for Gemini, OpenAI, Groq, OpenRouter, Claude, DeepSeek, xAI, Custom
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            colors = CardDefaults.cardColors(containerColor = ext.surfaceRaised)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Setup: Koi Bhi API Key Paste Karein", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Gemini (AIza... / Vertex Express AQ...), OpenAI (sk-...), Groq (gsk_...), OpenRouter (sk-or-...), Claude (sk-ant-...), DeepSeek ya Mistral — paste tap karein, endpoint auto-detect ho jayega.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasBuildSecret) {
                    Text(
                        text = "AI Studio Secret (GEMINI_API_KEY) active — test karne ke baad AI Studio Secrets panel se kabhi bhi hata sakte hain.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.success
                    )
                }

                val savedSummary = remember(storedKeys, prefs.activeProvider) {
                    val activeSavedKey = when (prefs.activeProvider) {
                        ProviderType.GEMINI -> storedKeys.geminiKey
                        ProviderType.OPENAI -> storedKeys.openAiKey
                        ProviderType.CLAUDE -> storedKeys.claudeKey
                        ProviderType.CUSTOM -> storedKeys.customApiKey
                    }
                    if (activeSavedKey.isNotBlank()) {
                        val preview = if (activeSavedKey.length > 10) {
                            "${activeSavedKey.take(6)}••••${activeSavedKey.takeLast(4)} (${activeSavedKey.length} chars)"
                        } else {
                            "${activeSavedKey.length} chars"
                        }
                        "Saved Active: ${prefs.activeProvider.label} • $preview"
                    } else if (storedKeys.customBaseUrl.isNotBlank()) {
                        "Saved Active: Custom Server (${storedKeys.customBaseUrl})"
                    } else {
                        null
                    }
                }
                if (savedSummary != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ext.divider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = savedSummary,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    geminiKey = ""
                                    openAiKey = ""
                                    claudeKey = ""
                                    customUrl = ""
                                    customKey = ""
                                    universalKeyInput = ""
                                    quickValidationError = null
                                    onSave(
                                        ProviderType.GEMINI,
                                        fallback,
                                        geminiModel,
                                        openAiModel,
                                        claudeModel,
                                        customModel,
                                        StoredKeysSnapshot(),
                                        limitText.toLongOrNull() ?: 500_000L,
                                        autoOffline,
                                        false
                                    )
                                }
                            ) {
                                Text("Clear Keys")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = universalKeyInput,
                    onValueChange = {
                        universalKeyInput = it
                        quickValidationError = null
                    },
                    label = { Text("Paste ANY API Key") },
                    placeholder = { Text("AIza... / AQ.... / sk-... / gsk_...") },
                    visualTransformation = vis,
                    singleLine = true,
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text.orEmpty()
                                    if (clip.isNotBlank()) {
                                        universalKeyInput = clip
                                        quickValidationError = null
                                    }
                                },
                                modifier = Modifier.testTag("paste_universal_api_key_button")
                            ) {
                                Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste API key from clipboard")
                            }
                            if (universalKeyInput.isNotEmpty()) {
                                IconButton(onClick = {
                                    universalKeyInput = ""
                                    quickValidationError = null
                                }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear key input")
                                }
                            }
                            IconButton(onClick = { showKeys = !showKeys }) {
                                Icon(
                                    imageVector = if (showKeys) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showKeys) "Hide API key" else "Show API key"
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("universal_api_key_input")
                )

                if (sanitizedQuick.isNotBlank()) {
                    val keyPreview = if (sanitizedQuick.length > 10) {
                        "${sanitizedQuick.take(6)}••••${sanitizedQuick.takeLast(4)}"
                    } else {
                        sanitizedQuick
                    }
                    val selectedPresetObj = com.example.brain.ApiKeyClassifier.presets.firstOrNull { it.id == selectedPresetId }
                    when {
                        selectedPresetObj != null -> {
                            Text(
                                text = "Selected: ${selectedPresetObj.label} • Key: $keyPreview (${sanitizedQuick.length} chars)",
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.success
                            )
                        }
                        detectedFromQuick != null -> {
                            Text(
                                text = "Detected: ${detectedFromQuick.serviceName} • Model: ${detectedFromQuick.defaultModel} • $keyPreview (${sanitizedQuick.length} chars)",
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.success
                            )
                        }
                        else -> {
                            Text(
                                text = "⚠ Key prefix auto-detect nahi hua ($keyPreview, ${sanitizedQuick.length} chars). Agar yeh Mistral, DeepSeek, ya Custom server ki key hai toh neeche sahi provider chip select karein.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.warning
                            )
                        }
                    }
                }

                Text("Provider Override (agar DeepSeek / Mistral / Together ho):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedPresetId == null,
                        onClick = {
                            selectedPresetId = null
                            quickValidationError = null
                        },
                        label = { Text("Auto-Detect") }
                    )
                    com.example.brain.ApiKeyClassifier.presets.forEach { preset ->
                        FilterChip(
                            selected = selectedPresetId == preset.id,
                            onClick = {
                                selectedPresetId = preset.id
                                quickValidationError = null
                            },
                            label = { Text(preset.label) }
                        )
                    }
                }

                if (!quickValidationError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = quickValidationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (sanitizedQuick.isNotBlank() && selectedPresetId == null && detectedFromQuick == null) {
                                quickValidationError = "Is API key ka provider auto-detect nahi hua (${sanitizedQuick.length} chars). Neeche di gayi list mein se sahi Provider chip (jaise Mistral / DeepSeek / OpenAI / Gemini) select karein, phir 'Save & Test Live' tap karein."
                                return@Button
                            }
                            quickValidationError = null
                            val draft = applyQuickKeyToDrafts()
                            onSave(
                                draft.active,
                                draft.fallback,
                                draft.geminiModel,
                                draft.openAiModel,
                                draft.claudeModel,
                                draft.customModel,
                                draft.keys,
                                limitText.toLongOrNull() ?: 500_000L,
                                autoOffline,
                                true
                            )
                        },
                        enabled = !isProbingApi,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("universal_save_test_button")
                    ) {
                        if (isProbingApi) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Testing...")
                        } else {
                            Text("Save & Test Live")
                        }
                    }
                    OutlinedButton(
                        onClick = onTestActiveApi,
                        enabled = !isProbingApi,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("test_saved_api_button")
                    ) {
                        Text("Test Saved")
                    }
                }

                if (!apiProbeResult.isNullOrBlank()) {
                    val isPass = apiProbeResult.startsWith("[PASS]")
                    Surface(
                        color = if (isPass) ext.success.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = apiProbeResult,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = if (isPass) ext.success else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Advanced Provider Config (Encrypted)", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(onClick = { showKeys = !showKeys }) {
                        Text(if (showKeys) "Hide Keys" else "Show Keys")
                    }
                }

                val draftKeys = StoredKeysSnapshot(
                    geminiKey = geminiKey,
                    openAiKey = openAiKey,
                    claudeKey = claudeKey,
                    customBaseUrl = customUrl,
                    customApiKey = customKey,
                    elevenLabsKey = elevenKey,
                    googleCloudTtsKey = googleTtsKey
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderType.entries.forEach { p ->
                        val ready = draftKeys.hasCredentialsFor(p)
                        FilterChip(
                            selected = active == p,
                            onClick = { active = p },
                            label = {
                                Text(if (ready) "${p.label} ✓" else p.label)
                            }
                        )
                    }
                }

                if (!draftKeys.hasCredentialsFor(active)) {
                    Text(
                        text = if (active == ProviderType.CUSTOM) {
                            "Custom / Home Server ke liye 'Home Server / Custom Base URL' ya Groq/OpenRouter/xAI key daalein."
                        } else {
                            "${active.label} selected hai — neeche key paste karke 'Encrypt & Save Keys' tap karein."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }

                Text("Quick Model Presets", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { geminiModel = "gemini-3.8-flash" }, label = { Text("Gemini 3.8 Flash") })
                    AssistChip(onClick = { geminiModel = "gemini-2.5-pro" }, label = { Text("Gemini 2.5 Pro") })
                    AssistChip(onClick = { openAiModel = "gpt-4o-mini" }, label = { Text("GPT-4o mini") })
                    AssistChip(onClick = { openAiModel = "gpt-4o" }, label = { Text("GPT-4o") })
                    AssistChip(onClick = { claudeModel = "claude-haiku-5-5" }, label = { Text("Claude Haiku 5.5") })
                    AssistChip(onClick = { customModel = "llama-3.3-70b-versatile" }, label = { Text("Groq Llama 3.3") })
                }

                Text("Fallback Provider", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderType.entries.forEach { p ->
                        FilterChip(
                            selected = fallback == p,
                            onClick = { fallback = p },
                            label = { Text(p.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    label = { Text("Gemini / Vertex Express API Key") },
                    visualTransformation = vis,
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) geminiKey = clip
                        }) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste Gemini API key")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = geminiModel, onValueChange = { geminiModel = it }, label = { Text("Gemini Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                OutlinedTextField(value = openAiKey, onValueChange = { openAiKey = it }, label = { Text("OpenAI API Key") }, visualTransformation = vis, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = openAiModel, onValueChange = { openAiModel = it }, label = { Text("OpenAI Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                OutlinedTextField(value = claudeKey, onValueChange = { claudeKey = it }, label = { Text("Claude API Key") }, visualTransformation = vis, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = claudeModel, onValueChange = { claudeModel = it }, label = { Text("Claude Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                OutlinedTextField(value = customUrl, onValueChange = { customUrl = it }, label = { Text("Custom / OpenAI-Compatible Base URL") }, placeholder = { Text("https://api.groq.com/openai/v1 or http://192.168.1.10:8000") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = customKey, onValueChange = { customKey = it }, label = { Text("Custom / 3rd-Party API Key") }, visualTransformation = vis, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = customModel, onValueChange = { customModel = it }, label = { Text("Custom Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                OutlinedTextField(value = googleTtsKey, onValueChange = { googleTtsKey = it }, label = { Text("Google Cloud TTS Key (optional)") }, visualTransformation = vis, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = elevenKey, onValueChange = { elevenKey = it }, label = { Text("ElevenLabs Key (optional)") }, visualTransformation = vis, singleLine = true, modifier = Modifier.fillMaxWidth())

                OutlinedTextField(
                    value = limitText,
                    onValueChange = { limitText = it.filter { c -> c.isDigit() } },
                    label = { Text("Monthly Token Limit") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-switch to Offline at 100%", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = autoOffline, onCheckedChange = { autoOffline = it })
                }

                Button(
                    onClick = {
                        val draft = applyQuickKeyToDrafts()
                        onSave(
                            draft.active,
                            draft.fallback,
                            draft.geminiModel,
                            draft.openAiModel,
                            draft.claudeModel,
                            draft.customModel,
                            draft.keys,
                            limitText.toLongOrNull() ?: 500_000L,
                            autoOffline,
                            true
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_models_keys_button")
                ) {
                    Text("Encrypt, Save & Test Keys")
                }
            }
        }

        // Phase 3 Optional Home-Server rea-video Skill Card
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Phase 3: Home Server Video Breakdown (rea-video)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Heavy ffmpeg & audio models run on your Home Server URL (Python 3.10+), not on 4 GB RAM phone. Face recognition, person lookup & dossiers are strictly blocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = videoUrlInput,
                    onValueChange = { videoUrlInput = it },
                    label = { Text("Video URL to analyze on Home Server") },
                    placeholder = { Text("https://example.com/lecture.mp4") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onRunVideoBreakdown(videoUrlInput) },
                    enabled = !isRunningVideoBreakdown,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("run_video_breakdown_button")
                ) {
                    if (isRunningVideoBreakdown) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isRunningVideoBreakdown) "Running on Home Server..." else "Run Video Breakdown")
                }
                if (!videoBreakdownResult.isNullOrBlank()) {
                    Surface(
                        color = ext.surfaceRaised,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = videoBreakdownResult,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceAndLanguageSection(
    prefs: AssistantPreferences,
    hindiPackStatus: String,
    activeVoiceBackend: String,
    lastVoiceError: String? = null,
    onSelectLanguage: (LanguagePref) -> Unit,
    onSaveTts: (TtsEngine, Float, VoicePersona, Boolean) -> Unit,
    onSetOfflineSttPreferred: (Boolean) -> Unit,
    onTestHindiVoice: () -> Unit
) {
    val ext = LocalBabluColors.current
    var selectedEngine by remember(prefs.ttsEngine) { mutableStateOf(prefs.ttsEngine) }
    var selectedPersona by remember(prefs.voicePersona) { mutableStateOf(prefs.voicePersona) }
    var realtimeStream by remember(prefs.realtimeVoiceStreaming) { mutableStateOf(prefs.realtimeVoiceStreaming) }
    var rate by remember(prefs.ttsRate) { mutableFloatStateOf(prefs.ttsRate) }

    Card(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, ext.divider),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                color = ext.surfaceRaised,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Active Voice Backend",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = activeVoiceBackend,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (!lastVoiceError.isNullOrBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("active_voice_backend_label")
                    )
                    Text(
                        text = hindiPackStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!lastVoiceError.isNullOrBlank()) {
                        Text(
                            text = "Cloud Voice Warning: $lastVoiceError",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("voice_error_banner")
                        )
                    }
                }
            }

            Text("Preferred Language", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LanguagePref.entries.forEach { lang ->
                    FilterChip(
                        selected = prefs.languagePref == lang,
                        onClick = { onSelectLanguage(lang) },
                        label = { Text(lang.label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Realtime Sentence Voice Streaming", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "AI likhte-likhte sentence-by-sentence turant bolna shuru karega",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = realtimeStream,
                    onCheckedChange = {
                        realtimeStream = it
                        onSaveTts(selectedEngine, rate, selectedPersona, it)
                    },
                    modifier = Modifier.testTag("realtime_voice_stream_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Prefer Offline STT Pack", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Requests on-device Android speech pack even when online",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = prefs.offlineSttPreferred,
                    onCheckedChange = onSetOfflineSttPreferred,
                    modifier = Modifier.testTag("offline_stt_switch")
                )
            }

            Text("Voice Persona (Tone & Character)", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoicePersona.entries.forEach { persona ->
                    FilterChip(
                        selected = selectedPersona == persona,
                        onClick = {
                            selectedPersona = persona
                            onSaveTts(selectedEngine, rate, persona, realtimeStream)
                        },
                        label = { Text(persona.label) },
                        modifier = Modifier.testTag("voice_persona_${persona.key}")
                    )
                }
            }
            Text(
                text = selectedPersona.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Realtime Neural Voice Engine", style = MaterialTheme.typography.titleSmall)
            TtsEngine.entries.forEach { engine ->
                FilterChip(
                    selected = selectedEngine == engine,
                    onClick = {
                        selectedEngine = engine
                        onSaveTts(engine, rate, selectedPersona, realtimeStream)
                    },
                    label = { Text("${engine.label} — ${engine.subtitle}") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tts_engine_${engine.key}")
                )
            }

            Text("Voice Speed: ${String.format("%.2f", rate)}x", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = rate,
                onValueChange = { rate = it },
                onValueChangeFinished = { onSaveTts(selectedEngine, rate, selectedPersona, realtimeStream) },
                valueRange = 0.7f..1.4f
            )

            Button(
                onClick = onTestHindiVoice,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("test_hindi_tts_button")
            ) {
                Text("Test Realtime Neural Voice")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModesAndToolsSection(
    prefs: AssistantPreferences,
    onSetMode: (AssistantMode) -> Unit,
    onSetFrankUnlocked: (Boolean) -> Unit,
    onSetToolPerm: (ToolName, ToolPermissionMode) -> Unit
) {
    val ext = LocalBabluColors.current
    val isOwner = prefs.speakerRole == SpeakerRole.OWNER
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Personality Mode", style = MaterialTheme.typography.titleSmall)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Unlock Frank Mode (Owner only)", style = MaterialTheme.typography.bodyMedium)
                        Text("Blunt tone only — safety & tool limits stay strict.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = prefs.frankModeUnlocked,
                        enabled = isOwner,
                        onCheckedChange = onSetFrankUnlocked
                    )
                }
                AssistantMode.entries.forEach { mode ->
                    val enabled = mode != AssistantMode.FRANK || prefs.frankModeUnlocked
                    FilterChip(
                        selected = prefs.activeMode == mode,
                        enabled = enabled,
                        onClick = { onSetMode(mode) },
                        label = { Text("${mode.label}: ${mode.description}") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tool Permissions (Ask / Auto / Off)", style = MaterialTheme.typography.titleSmall)
                ToolName.entries.forEach { tool ->
                    val current = if (tool == ToolName.RUN_TERMINAL) ToolPermissionMode.ASK else (prefs.toolPermissions[tool] ?: tool.defaultPermission)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (tool == ToolName.RUN_TERMINAL) "${tool.label} (Locked to ASK)" else tool.label,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ToolPermissionMode.entries.forEach { perm ->
                                FilterChip(
                                    selected = current == perm,
                                    enabled = isOwner && tool != ToolName.RUN_TERMINAL,
                                    onClick = { onSetToolPerm(tool, perm) },
                                    label = { Text(perm.label) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalizeSection(
    prefs: AssistantPreferences,
    onSave: (String, String, String, OrbColorOption, LauncherAliasPreset) -> Unit,
    onSetDarkTheme: (Boolean) -> Unit
) {
    val ext = LocalBabluColors.current
    var name by remember(prefs.assistantName) { mutableStateOf(prefs.assistantName) }
    var owner by remember(prefs.ownerName) { mutableStateOf(prefs.ownerName) }
    var wake by remember(prefs.wakeWordPhrase) { mutableStateOf(prefs.wakeWordPhrase) }
    var orbColor by remember(prefs.orbColor) { mutableStateOf(prefs.orbColor) }
    var alias by remember(prefs.launcherAlias) { mutableStateOf(prefs.launcherAlias) }

    Card(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, ext.divider),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    wake = "Hey ${it.ifBlank { "Bablu" }}"
                },
                label = { Text("Assistant Name ({assistant_name})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("personalize_name_input")
            )
            OutlinedTextField(
                value = owner,
                onValueChange = { owner = it },
                label = { Text("Owner Name ({owner_name})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = wake,
                onValueChange = { wake = it },
                label = { Text("Wake Word") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Orb Colour", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OrbColorOption.entries.forEach { opt ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(opt.primaryHex))
                            .border(if (orbColor == opt) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { orbColor = opt }
                    )
                }
            }

            Text("Launcher Label Preset (3 Activity Aliases)", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LauncherAliasPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = alias == preset,
                        onClick = { alias = preset },
                        label = { Text(preset.displayName) }
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Dark Theme (#0B1220)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = prefs.darkTheme, onCheckedChange = onSetDarkTheme)
            }

            Button(
                onClick = { onSave(name, owner, wake, orbColor, alias) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_personalize_button")
            ) {
                Text("Apply Personalization")
            }
        }
    }
}

@Composable
fun PermissionsAndColorOsSection(
    prefs: AssistantPreferences,
    isBatteryIgnored: Boolean,
    isCallScreeningEnabled: Boolean,
    isNotificationListenerEnabled: Boolean,
    isWhatsappAccessibilityEnabled: Boolean,
    onSetWhatsappAutoSend: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSaveSafFolder: (Uri) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalBabluColors.current
    var permTick by remember { mutableStateOf(0) }

    val multiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permTick++
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onSaveSafFolder(treeUri)
        }
    }

    fun hasPerm(p: String): Boolean =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    val overlayGranted = Settings.canDrawOverlays(context)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Runtime Permissions (tick $permTick)", style = MaterialTheme.typography.titleSmall)
                PermRow("Microphone (Voice & Wake Word)", hasPerm(Manifest.permission.RECORD_AUDIO), ext.success, ext.warning)
                PermRow("Location (Geofence Rules)", hasPerm(Manifest.permission.ACCESS_FINE_LOCATION), ext.success, ext.warning)
                PermRow("Contacts (Call & SMS by name)", hasPerm(Manifest.permission.READ_CONTACTS), ext.success, ext.warning)
                PermRow("Phone Call (ACTION_CALL)", hasPerm(Manifest.permission.CALL_PHONE), ext.success, ext.warning)
                PermRow("Send SMS & Auto-Reply", hasPerm(Manifest.permission.SEND_SMS), ext.success, ext.warning)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    PermRow("Notifications (Mic Service)", hasPerm(Manifest.permission.POST_NOTIFICATIONS), ext.success, ext.warning)
                }
                PermRow("Call Screening Role", isCallScreeningEnabled, ext.success, ext.warning)
                PermRow("Notification Silence/Summary", isNotificationListenerEnabled, ext.success, ext.warning)
                PermRow("Lock-Screen Overlay", overlayGranted, ext.success, ext.warning)
                PermRow("SAF Indexed Folder", prefs.safFolderUri.isNotBlank(), ext.success, ext.warning)

                Button(
                    onClick = {
                        val list = mutableListOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                            Manifest.permission.READ_CONTACTS,
                            Manifest.permission.CALL_PHONE,
                            Manifest.permission.SEND_SMS
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            list.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        multiLauncher.launch(list.toTypedArray())
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Grant Runtime Permissions")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenDndSettings, modifier = Modifier.weight(1f)) {
                        Text("DND Access")
                    }
                    OutlinedButton(onClick = onOpenOverlaySettings, modifier = Modifier.weight(1f)) {
                        Text("Overlay")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRequestCallScreeningRole, modifier = Modifier.weight(1f)) {
                        Text("Call Screen")
                    }
                    OutlinedButton(onClick = onOpenNotificationListenerSettings, modifier = Modifier.weight(1f)) {
                        Text("Notif Access")
                    }
                }
                OutlinedButton(
                    onClick = { folderPicker.launch(null) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("link_saf_folder_button")
                ) {
                    Text(if (prefs.safFolderUri.isBlank()) "Link SAF Folder (Zero Storage Perm)" else "Change Linked SAF Folder")
                }
            }
        }

        // Phase 3 WhatsApp Accessibility (Sideload Optional) Card
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("WhatsApp Accessibility (Sideload Optional)", style = MaterialTheme.typography.titleSmall)
                PermRow("Accessibility Service", isWhatsappAccessibilityEnabled, ext.success, ext.warning)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-click WhatsApp Send after Confirm", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Strict 30s single-use TTL armed only after user confirms in Chat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.whatsappAutoSend,
                        onCheckedChange = onSetWhatsappAutoSend,
                        modifier = Modifier.testTag("whatsapp_autosend_switch")
                    )
                }
                OutlinedButton(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_accessibility_settings_button")
                ) {
                    Text("Open Android Accessibility Settings")
                }
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Realme 5s / ColorOS Battery Guide", style = MaterialTheme.typography.titleSmall)
                Text("1. App Info -> Battery usage -> Allow background activity & Auto-launch ON.", style = MaterialTheme.typography.bodySmall)
                Text("2. Battery Optimization -> Set to 'No restrictions' (${if (isBatteryIgnored) "Already OK" else "Needs change"}).", style = MaterialTheme.typography.bodySmall)
                Text("3. Open Recents -> Tap menu on card -> Lock app so ColorOS does not kill mic service.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenBatterySettings, modifier = Modifier.weight(1f)) {
                        Text("Battery Opt")
                    }
                    OutlinedButton(onClick = onOpenAppSettings, modifier = Modifier.weight(1f)) {
                        Text("App Info")
                    }
                }
            }
        }
    }
}

@Composable
private fun PermRow(label: String, granted: Boolean, okColor: Color, warnColor: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = if (granted) "GRANTED" else "NEEDED",
            style = MaterialTheme.typography.labelSmall,
            color = if (granted) okColor else warnColor
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FamilyAndPrivacySection(
    prefs: AssistantPreferences,
    members: List<FamilyMemberEntity>,
    auditLogs: List<AuditLogEntity>,
    onSelectSpeaker: (SpeakerRole, String) -> Unit,
    onAddMember: (String, SpeakerRole, String) -> Unit,
    onClearHistory: () -> Unit
) {
    val ext = LocalBabluColors.current
    var newName by remember { mutableStateOf("") }
    var newRel by remember { mutableStateOf("") }
    var newRole by remember { mutableStateOf(SpeakerRole.FAMILY) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Active Speaker Profile", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Voice ID convenience only — PIN/Fingerprint still guards sensitive actions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    members.forEach { m ->
                        val role = SpeakerRole.entries.firstOrNull { it.key == m.roleKey } ?: SpeakerRole.GUEST
                        FilterChip(
                            selected = prefs.speakerName == m.name && prefs.speakerRole == role,
                            onClick = { onSelectSpeaker(role, m.name) },
                            label = { Text("${m.name} (${role.label})") }
                        )
                    }
                }

                OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Add Family / Guest Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = newRel, onValueChange = { newRel = it }, label = { Text("Relation") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeakerRole.entries.forEach { r ->
                        FilterChip(selected = newRole == r, onClick = { newRole = r }, label = { Text(r.label) })
                    }
                }
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onAddMember(newName, newRole, newRel)
                            newName = ""
                            newRel = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Add Member")
                }
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Privacy & Local Audit (${auditLogs.size} entries)", style = MaterialTheme.typography.titleSmall)
                auditLogs.take(5).forEach { log ->
                    Text(
                        text = "• ${log.action} (${log.status}) — ${log.details}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                }
                OutlinedButton(onClick = onClearHistory, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text("Clear Chat & Audit History")
                }
            }
        }
    }
}

private data class NormalizedSaveDraft(
    val active: ProviderType,
    val fallback: ProviderType,
    val geminiModel: String,
    val openAiModel: String,
    val claudeModel: String,
    val customModel: String,
    val keys: StoredKeysSnapshot
)
