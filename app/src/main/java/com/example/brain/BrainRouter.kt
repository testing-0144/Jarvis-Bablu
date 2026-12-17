package com.example.brain

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.example.data.BabluRepository
import com.example.data.local.AssistantPreferences
import com.example.data.local.StoredKeysSnapshot
import com.example.files.SafFileAssistant
import com.example.model.ProviderType
import com.example.ota.LiveOtaConfigManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class BrainTurnResponse(
    val replyText: String,
    val toolCall: ParsedToolCall?,
    val providerUsed: String,
    val modelUsed: String = "",
    val inputTokens: Int,
    val outputTokens: Int,
    val thresholdWarning: String? = null,
    val usedOfflineFallback: Boolean = false
)

data class ApiProbeTelemetry(
    val providerLabel: String,
    val modelName: String,
    val latencyMs: Long,
    val inputTokens: Int,
    val outputTokens: Int,
    val replyPreview: String
)

class BrainRouter(
    private val context: Context,
    private val repository: BabluRepository,
    private val safFileAssistant: SafFileAssistant,
    private val geminiBaseUrl: String = "https://generativelanguage.googleapis.com",
    private val openAiBaseUrl: String = "https://api.openai.com/v1",
    private val claudeBaseUrl: String = "https://api.anthropic.com/v1/messages",
    private val liveOtaConfigManager: LiveOtaConfigManager? = null,
    private val vertexExpressBaseUrl: String = "https://aiplatform.googleapis.com"
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun isNetworkOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun resolveEffectiveConfig(
        prefs: AssistantPreferences,
        rawKeys: StoredKeysSnapshot
    ): NormalizedProviderConfig {
        val remote = liveOtaConfigManager?.currentState()?.remoteModels
        return ApiKeyClassifier.normalizeForSave(
            active = prefs.activeProvider,
            fallback = prefs.fallbackProvider,
            geminiModel = remote?.geminiModel?.takeIf { it.isNotBlank() } ?: prefs.geminiModel,
            openAiModel = remote?.openAiModel?.takeIf { it.isNotBlank() } ?: prefs.openAiModel,
            claudeModel = remote?.claudeModel?.takeIf { it.isNotBlank() } ?: prefs.claudeModel,
            customModel = remote?.customModel?.takeIf { it.isNotBlank() } ?: prefs.customModel,
            rawKeys = rawKeys
        )
    }

    suspend fun processUserTurn(
        userText: String,
        inputType: String,
        monthlyTokensUsed: Long,
        attachmentContext: String? = null,
        attachmentUri: Uri? = null,
        onPartialText: ((String) -> Unit)? = null
    ): BrainTurnResponse = withContext(Dispatchers.IO) {
        val prefs = repository.nameStore.getSnapshot()
        val rawKeys = repository.keyVault.getSnapshot()
        val config = resolveEffectiveConfig(prefs, rawKeys)
        val keys = config.keys
        val activeRules = repository.database.locationRuleDao().getActiveRules()
        val online = isNetworkOnline()

        if (prefs.killSwitchActive) {
            return@withContext BrainTurnResponse(
                replyText = "Automation abhi paused hai kyunki Kill Switch ON hai.",
                toolCall = null,
                providerUsed = "KillSwitch",
                inputTokens = 0,
                outputTokens = 0,
                usedOfflineFallback = true
            )
        }

        val limit = prefs.monthlyTokenLimit.coerceAtLeast(1L)
        val pct = ((monthlyTokensUsed * 100L) / limit).toInt()
        val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        var thresholdNote: String? = null
        if (pct >= 100 && !prefs.alerted100) {
            repository.nameStore.markThresholdAlerted(monthKey, 100)
            thresholdNote = "Monthly token limit 100% ho gaya ($monthlyTokensUsed / $limit). Offline mode ya provider switch suggest karta hoon."
        } else if (pct >= 90 && !prefs.alerted90) {
            repository.nameStore.markThresholdAlerted(monthKey, 90)
            thresholdNote = "Dhyan dein: Monthly tokens 90% reach ho gaye hain ($monthlyTokensUsed / $limit)."
        } else if (pct >= 70 && !prefs.alerted70) {
            repository.nameStore.markThresholdAlerted(monthKey, 70)
            thresholdNote = "Heads up: Monthly tokens 70% use ho chuke hain ($monthlyTokensUsed / $limit)."
        }

        if (pct >= 100 && prefs.autoOfflineAtLimit) {
            val offline = OfflineCommandParser.parse(userText, prefs.assistantName, prefs.ownerName)
            return@withContext BrainTurnResponse(
                replyText = offline.reply,
                toolCall = offline.toolCall,
                providerUsed = "Offline (Budget Cap)",
                inputTokens = 0,
                outputTokens = 0,
                thresholdWarning = thresholdNote,
                usedOfflineFallback = true
            )
        }

        val attachmentPreview = attachmentUri?.let { uri ->
            runCatching { safFileAssistant.readTextPreview(uri, maxChars = 3000) }.getOrDefault("")
        }.orEmpty()

        val providerErrors = mutableListOf<String>()

        if (online && keys.hasAnyOnlineLlmKey()) {
            val liveOta = runCatching { liveOtaConfigManager?.getSnapshot() }.getOrNull()
            val systemPrompt = PromptBuilder.buildOnlineSystemPrompt(
                prefs = prefs,
                inputType = inputType,
                isOnline = true,
                tokensUsedThisMonth = monthlyTokensUsed,
                activeRules = activeRules,
                liveOtaState = liveOta
            )
            val fullUserText = buildString {
                append(userText)
                if (!attachmentContext.isNullOrBlank()) {
                    append("\n\n[Attached item metadata: $attachmentContext]")
                }
                if (attachmentPreview.isNotBlank()) {
                    append("\n[Attached document text preview:\n$attachmentPreview\n]")
                }
            }

            // Try effective activeProvider first, then fallbackProvider, then any other configured provider
            val candidates = (listOf(config.activeProvider, prefs.activeProvider, config.fallbackProvider) + ProviderType.entries).distinct()
            for (provider in candidates) {
                if (!keys.hasCredentialsFor(provider)) continue
                when (val outcome = callProviderSafe(provider, config, keys, systemPrompt, fullUserText, onPartialText)) {
                    is ProviderOutcome.Success -> {
                        repository.recordTokenUsage(
                            provider = outcome.providerLabel,
                            model = outcome.modelUsed,
                            inputTokens = outcome.inputTokens,
                            outputTokens = outcome.outputTokens
                        )
                        val parsed = OfflineCommandParser.parseStructuredModelResponse(outcome.text)
                        return@withContext BrainTurnResponse(
                            replyText = parsed.reply,
                            toolCall = parsed.toolCall,
                            providerUsed = outcome.providerLabel,
                            modelUsed = outcome.modelUsed,
                            inputTokens = outcome.inputTokens,
                            outputTokens = outcome.outputTokens,
                            thresholdWarning = thresholdNote,
                            usedOfflineFallback = false
                        )
                    }
                    is ProviderOutcome.Failure -> {
                        providerErrors.add("${provider.label}: ${outcome.reason}")
                    }
                }
            }
        }

        // If user attached a file/photo offline, provide an immediate local SAF summary
        if (attachmentUri != null) {
            val offlineSummary = safFileAssistant.summarizeUriOffline(attachmentUri)
            return@withContext BrainTurnResponse(
                replyText = offlineSummary,
                toolCall = null,
                providerUsed = "Local SAF",
                inputTokens = 0,
                outputTokens = 0,
                thresholdWarning = thresholdNote,
                usedOfflineFallback = true
            )
        }

        // Offline / Fallback local parser
        val offline = OfflineCommandParser.parse(userText, prefs.assistantName, prefs.ownerName)
        val finalReply = when {
            offline.toolCall != null -> offline.reply
            providerErrors.isNotEmpty() -> {
                val errSummary = providerErrors.joinToString(" | ")
                "Online API fail hui ($errSummary). Settings > Models & Keys mein key check ya 'Save & Test Live' try karein."
            }
            online && !keys.hasAnyOnlineLlmKey() -> {
                "Internet ON hai par koi API key saved nahi hai. Settings > Models & Keys mein koi bhi API key (Gemini, OpenAI, Groq, OpenRouter, Claude ya Custom) paste karke Save karein."
            }
            else -> offline.reply
        }

        BrainTurnResponse(
            replyText = finalReply,
            toolCall = offline.toolCall,
            providerUsed = if (providerErrors.isNotEmpty()) "API Error" else if (online) "Local Rules + MiniModel" else "Offline MiniModel",
            inputTokens = 0,
            outputTokens = 0,
            thresholdWarning = thresholdNote,
            usedOfflineFallback = true
        )
    }

    suspend fun runUtilityPrompt(
        systemPrompt: String,
        userPrompt: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val prefs = repository.nameStore.getSnapshot()
        if (prefs.killSwitchActive) {
            return@withContext Result.failure(IllegalStateException("Kill Switch ON hai — AI skill paused hai."))
        }
        if (!isNetworkOnline()) {
            return@withContext Result.failure(IllegalStateException("Internet offline hai — online LLM skill ke liye network chahiye."))
        }
        val config = resolveEffectiveConfig(prefs, repository.keyVault.getSnapshot())
        val keys = config.keys
        if (!keys.hasAnyOnlineLlmKey()) {
            return@withContext Result.failure(IllegalStateException("Settings > Models & Keys mein koi active API key ya Home Server URL save karein."))
        }

        val candidates = (listOf(config.activeProvider, prefs.activeProvider, config.fallbackProvider) + ProviderType.entries).distinct()
        val errors = mutableListOf<String>()
        for (provider in candidates) {
            if (!keys.hasCredentialsFor(provider)) continue
            when (val outcome = callProviderSafe(provider, config, keys, systemPrompt, userPrompt)) {
                is ProviderOutcome.Success -> {
                    repository.recordTokenUsage(
                        provider = outcome.providerLabel,
                        model = outcome.modelUsed,
                        inputTokens = outcome.inputTokens,
                        outputTokens = outcome.outputTokens
                    )
                    return@withContext Result.success(outcome.providerLabel to outcome.text)
                }
                is ProviderOutcome.Failure -> errors.add("${provider.label}: ${outcome.reason}")
            }
        }
        Result.failure(IllegalStateException(errors.joinToString(" | ").ifBlank { "Koi LLM provider respond nahi kar raha." }))
    }

    suspend fun runLiveApiProbe(): Result<ApiProbeTelemetry> = withContext(Dispatchers.IO) {
        val prefs = repository.nameStore.getSnapshot()
        if (prefs.killSwitchActive) {
            return@withContext Result.failure(IllegalStateException("Kill Switch ON hai — API probe paused."))
        }
        if (!isNetworkOnline()) {
            return@withContext Result.failure(IllegalStateException("Device offline hai — internet ON karein."))
        }
        val config = resolveEffectiveConfig(prefs, repository.keyVault.getSnapshot())
        val keys = config.keys
        if (!keys.hasAnyOnlineLlmKey()) {
            return@withContext Result.failure(IllegalStateException("Koi API key ya Custom Base URL saved nahi hai. Settings > Models & Keys mein add karein."))
        }

        val candidates = (listOf(config.activeProvider, prefs.activeProvider, config.fallbackProvider) + ProviderType.entries).distinct()
        val errors = mutableListOf<String>()
        for (provider in candidates) {
            if (!keys.hasCredentialsFor(provider)) continue
            val start = System.currentTimeMillis()
            val outcome = callProviderSafe(
                provider = provider,
                config = config,
                keys = keys,
                systemPrompt = "You are a connectivity check endpoint. Reply briefly with: LIVE OK",
                userText = "Ping test from Bablu Terminal. Confirm live response."
            )
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            when (outcome) {
                is ProviderOutcome.Success -> {
                    repository.recordTokenUsage(
                        provider = outcome.providerLabel,
                        model = outcome.modelUsed,
                        inputTokens = outcome.inputTokens,
                        outputTokens = outcome.outputTokens
                    )
                    return@withContext Result.success(
                        ApiProbeTelemetry(
                            providerLabel = outcome.providerLabel,
                            modelName = outcome.modelUsed,
                            latencyMs = elapsed,
                            inputTokens = outcome.inputTokens,
                            outputTokens = outcome.outputTokens,
                            replyPreview = outcome.text.take(120)
                        )
                    )
                }
                is ProviderOutcome.Failure -> errors.add("${provider.label}: ${outcome.reason}")
            }
        }
        Result.failure(IllegalStateException(errors.joinToString(" | ").ifBlank { "API probe failed." }))
    }

    private sealed class ProviderOutcome {
        data class Success(
            val text: String,
            val inputTokens: Int,
            val outputTokens: Int,
            val providerLabel: String,
            val modelUsed: String
        ) : ProviderOutcome()

        data class Failure(val reason: String, val httpCode: Int = 0) : ProviderOutcome()
    }

    private fun callProviderSafe(
        provider: ProviderType,
        config: NormalizedProviderConfig,
        keys: StoredKeysSnapshot,
        systemPrompt: String,
        userText: String,
        onPartialText: ((String) -> Unit)? = null
    ): ProviderOutcome = runCatching {
        when (provider) {
            ProviderType.GEMINI -> callGemini(keys.geminiKey, config.geminiModel, systemPrompt, userText, onPartialText)
            ProviderType.OPENAI -> callOpenAiCompatible(
                baseUrl = openAiBaseUrl,
                apiKey = keys.openAiKey,
                model = config.openAiModel,
                providerLabel = ProviderType.OPENAI.label,
                systemPrompt = systemPrompt,
                userText = userText,
                onPartialText = onPartialText
            )
            ProviderType.CUSTOM -> {
                val effectiveBaseUrl = keys.customBaseUrl.ifBlank {
                    ApiKeyClassifier.inferBaseUrlForKey(keys.customApiKey).orEmpty()
                }
                val normalizedBase = normalizeBaseUrl(effectiveBaseUrl)
                val detectedService = ApiKeyClassifier.detect(keys.customApiKey)?.serviceName
                val effectiveModel = if (config.customModel.isBlank() || config.customModel == ProviderType.CUSTOM.defaultModel) {
                    ApiKeyClassifier.inferDefaultModelForBaseUrl(normalizedBase)
                } else {
                    config.customModel
                }
                callOpenAiCompatible(
                    baseUrl = normalizedBase,
                    apiKey = keys.customApiKey,
                    model = effectiveModel,
                    providerLabel = detectedService ?: ProviderType.CUSTOM.label,
                    systemPrompt = systemPrompt,
                    userText = userText,
                    onPartialText = onPartialText
                )
            }
            ProviderType.CLAUDE -> callClaude(keys.claudeKey, config.claudeModel, systemPrompt, userText)
        }
    }.getOrElse { ex ->
        ProviderOutcome.Failure(ex.localizedMessage ?: ex.javaClass.simpleName)
    }

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        val isLocal = trimmed.startsWith("localhost") ||
            trimmed.startsWith("127.") ||
            trimmed.startsWith("192.168.") ||
            trimmed.startsWith("10.") ||
            trimmed.startsWith("172.")
        return if (isLocal) "http://$trimmed" else "https://$trimmed"
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String,
        onPartialText: ((String) -> Unit)? = null
    ): ProviderOutcome {
        val cleanModel = model.trim().removePrefix("models/").ifBlank { ProviderType.GEMINI.defaultModel }
        val isVertexExpress = ApiKeyClassifier.sanitizeKey(apiKey).startsWith("AQ.")
        val modelsToTry = if (isVertexExpress) {
            listOf(cleanModel, "gemini-3.8-flash", "gemini-2.5-flash").distinct()
        } else {
            listOf(cleanModel, "gemini-3.8-flash").distinct()
        }
        var lastFailure: ProviderOutcome.Failure = ProviderOutcome.Failure("Gemini request failed")

        for (candidateModel in modelsToTry) {
            val outcome = callGeminiSingleModel(apiKey, candidateModel, systemPrompt, userText, onPartialText)
            when (outcome) {
                is ProviderOutcome.Success -> return outcome
                is ProviderOutcome.Failure -> {
                    lastFailure = outcome
                    val isModelMissing = outcome.httpCode == 404 ||
                        outcome.reason.contains("not found", ignoreCase = true) ||
                        outcome.reason.contains("not supported for generateContent", ignoreCase = true)
                    if (!isModelMissing) {
                        return outcome
                    }
                }
            }
        }
        return lastFailure
    }

    private fun callGeminiSingleModel(
        apiKey: String,
        cleanModel: String,
        systemPrompt: String,
        userText: String,
        onPartialText: ((String) -> Unit)? = null
    ): ProviderOutcome {
        val sanitizedKey = ApiKeyClassifier.sanitizeKey(apiKey)
        val encodedKey = URLEncoder.encode(sanitizedKey, "UTF-8")
        val isVertexExpress = sanitizedKey.startsWith("AQ.")
        val base = if (isVertexExpress) vertexExpressBaseUrl.trimEnd('/') else geminiBaseUrl.trimEnd('/')
        val modelPrefix = if (isVertexExpress) "v1/publishers/google/models" else "v1beta/models"
        val bodyJson = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userText)))))
            put("generationConfig", JSONObject().put("temperature", 0.4).put("maxOutputTokens", 2048))
        }

        if (onPartialText != null) {
            val streamUrl = "$base/$modelPrefix/$cleanModel:streamGenerateContent?alt=sse&key=$encodedKey"
            val streamReqBuilder = Request.Builder().url(streamUrl).post(bodyJson.toString().toRequestBody(jsonMedia))
            if (isVertexExpress) streamReqBuilder.header("x-goog-api-key", sanitizedKey)
            httpClient.newCall(streamReqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("text/event-stream")) {
                        val full = StringBuilder()
                        var inTok = estimateTokens(systemPrompt + userText)
                        var outTok = 0
                        val reader = resp.body?.charStream()?.buffered()
                        if (reader != null) {
                            var line: String? = reader.readLine()
                            while (line != null) {
                                val trimmedLine = line.trim()
                                if (trimmedLine.startsWith("data:")) {
                                    val dataStr = trimmedLine.removePrefix("data:").trim()
                                    if (dataStr.isNotBlank() && dataStr != "[DONE]") {
                                        runCatching {
                                            val chunkJson = JSONObject(dataStr)
                                            val delta = extractGeminiTextFromJson(chunkJson)
                                            if (delta.isNotEmpty()) {
                                                full.append(delta)
                                                onPartialText(full.toString())
                                            }
                                            chunkJson.optJSONObject("usageMetadata")?.let { usage ->
                                                if (usage.has("promptTokenCount")) inTok = usage.optInt("promptTokenCount", inTok)
                                                if (usage.has("candidatesTokenCount")) outTok = usage.optInt("candidatesTokenCount", outTok)
                                            }
                                        }
                                    }
                                }
                                line = reader.readLine()
                            }
                        }
                        val finalStr = full.toString().trim()
                        if (finalStr.isNotBlank()) {
                            return ProviderOutcome.Success(
                                text = finalStr,
                                inputTokens = inTok,
                                outputTokens = outTok.coerceAtLeast(estimateTokens(finalStr)),
                                providerLabel = if (isVertexExpress) "Vertex Express Gemini" else ProviderType.GEMINI.label,
                                modelUsed = cleanModel
                            )
                        }
                    } else {
                        val raw = resp.body?.string().orEmpty()
                        return parseGeminiNonStreamResponse(raw, systemPrompt, userText, cleanModel)
                    }
                } else if (resp.code != 404 && resp.code != 405) {
                    val raw = resp.body?.string().orEmpty()
                    return ProviderOutcome.Failure("HTTP ${resp.code} ${formatGeminiError(resp.code, extractApiError(raw))}", resp.code)
                }
            }
        }

        val url = "$base/$modelPrefix/$cleanModel:generateContent?key=$encodedKey"
        val reqBuilder = Request.Builder().url(url).post(bodyJson.toString().toRequestBody(jsonMedia))
        if (isVertexExpress) reqBuilder.header("x-goog-api-key", sanitizedKey)
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return ProviderOutcome.Failure("HTTP ${resp.code} ${formatGeminiError(resp.code, extractApiError(raw))}", resp.code)
            }
            return parseGeminiNonStreamResponse(raw, systemPrompt, userText, cleanModel).let { res ->
                if (res is ProviderOutcome.Success && isVertexExpress) {
                    res.copy(providerLabel = "Vertex Express Gemini")
                } else {
                    res
                }
            }
        }
    }

    private fun formatGeminiError(httpCode: Int, extracted: String): String {
        return if (httpCode == 400 && extracted.contains("API key not valid", ignoreCase = true)) {
            "$extracted — Check karein: AI Studio se 'AIza...' ya Vertex AI Express Mode se active 'AQ....' key copy karein (Firebase Web key nahi)."
        } else {
            extracted
        }
    }

    private fun extractGeminiTextFromJson(json: JSONObject): String {
        val parts = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return ""
        return buildString {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (!part.optBoolean("thought", false)) {
                    val chunk = part.optString("text", "")
                    if (chunk.isNotEmpty()) append(chunk)
                }
            }
        }
    }

    private fun parseGeminiNonStreamResponse(
        raw: String,
        systemPrompt: String,
        userText: String,
        modelUsed: String
    ): ProviderOutcome {
        val json = JSONObject(raw)
        val text = extractGeminiTextFromJson(json).trim()
        if (text.isBlank()) return ProviderOutcome.Failure("Empty response from Gemini")
        val usage = json.optJSONObject("usageMetadata")
        val inTok = usage?.optInt("promptTokenCount", estimateTokens(systemPrompt + userText)) ?: estimateTokens(systemPrompt + userText)
        val outTok = usage?.optInt("candidatesTokenCount", estimateTokens(text)) ?: estimateTokens(text)
        return ProviderOutcome.Success(text, inTok, outTok, ProviderType.GEMINI.label, modelUsed)
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        providerLabel: String,
        systemPrompt: String,
        userText: String,
        onPartialText: ((String) -> Unit)? = null
    ): ProviderOutcome {
        val cleanBase = baseUrl.trimEnd('/')
        val endpoint = when {
            cleanBase.endsWith("/chat/completions") -> cleanBase
            cleanBase.contains("api.perplexity.ai", ignoreCase = true) -> "$cleanBase/chat/completions"
            cleanBase.endsWith("/v1") || cleanBase.endsWith("/openai") -> "$cleanBase/chat/completions"
            else -> "$cleanBase/v1/chat/completions"
        }
        val cleanModel = model.trim().ifBlank { ApiKeyClassifier.inferDefaultModelForBaseUrl(cleanBase) }

        if (onPartialText != null) {
            val streamOutcome = executeOpenAiRequest(
                endpoint = endpoint,
                cleanBase = cleanBase,
                apiKey = apiKey,
                cleanModel = cleanModel,
                providerLabel = providerLabel,
                systemPrompt = systemPrompt,
                userText = userText,
                stream = true,
                onPartialText = onPartialText
            )
            if (streamOutcome is ProviderOutcome.Success) return streamOutcome
            if (streamOutcome is ProviderOutcome.Failure && streamOutcome.httpCode in listOf(401, 403, 429)) {
                return streamOutcome
            }
        }

        return executeOpenAiRequest(
            endpoint = endpoint,
            cleanBase = cleanBase,
            apiKey = apiKey,
            cleanModel = cleanModel,
            providerLabel = providerLabel,
            systemPrompt = systemPrompt,
            userText = userText,
            stream = false,
            onPartialText = null
        )
    }

    private fun executeOpenAiRequest(
        endpoint: String,
        cleanBase: String,
        apiKey: String,
        cleanModel: String,
        providerLabel: String,
        systemPrompt: String,
        userText: String,
        stream: Boolean,
        onPartialText: ((String) -> Unit)?
    ): ProviderOutcome {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userText))
        val bodyJson = JSONObject().apply {
            put("model", cleanModel)
            put("messages", messages)
            put("temperature", 0.4)
            put("max_tokens", 1024)
            if (stream) {
                put("stream", true)
                put("stream_options", JSONObject().put("include_usage", true))
            }
        }
        val builder = Request.Builder().url(endpoint).post(bodyJson.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        if (cleanBase.contains("openrouter.ai", ignoreCase = true)) {
            builder.header("HTTP-Referer", "https://bablu.assistant.local")
            builder.header("X-Title", "Bablu Assistant")
        }
        httpClient.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val raw = resp.body?.string().orEmpty()
                return ProviderOutcome.Failure("HTTP ${resp.code} ${extractApiError(raw)}", resp.code)
            }
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (stream && onPartialText != null && contentType.contains("text/event-stream")) {
                val full = StringBuilder()
                var inTok = estimateTokens(systemPrompt + userText)
                var outTok = 0
                val reader = resp.body?.charStream()?.buffered()
                if (reader != null) {
                    var line: String? = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim()
                        if (trimmed.startsWith("data:")) {
                            val dataStr = trimmed.removePrefix("data:").trim()
                            if (dataStr == "[DONE]") break
                            runCatching {
                                val obj = JSONObject(dataStr)
                                val delta = obj.optJSONArray("choices")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("delta")
                                    ?.optString("content", "")
                                    .orEmpty()
                                if (delta.isNotEmpty()) {
                                    full.append(delta)
                                    onPartialText(full.toString())
                                }
                                obj.optJSONObject("usage")?.let { usage ->
                                    if (usage.has("prompt_tokens")) inTok = usage.optInt("prompt_tokens", inTok)
                                    if (usage.has("completion_tokens")) outTok = usage.optInt("completion_tokens", outTok)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
                val finalStr = full.toString().trim()
                if (finalStr.isNotBlank()) {
                    return ProviderOutcome.Success(
                        text = finalStr,
                        inputTokens = inTok,
                        outputTokens = outTok.coerceAtLeast(estimateTokens(finalStr)),
                        providerLabel = providerLabel,
                        modelUsed = cleanModel
                    )
                }
                return ProviderOutcome.Failure("Empty SSE stream from $providerLabel")
            }
            val raw = resp.body?.string().orEmpty()
            val json = JSONObject(raw)
            val text = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content", "")
                .orEmpty()
            if (text.isBlank()) return ProviderOutcome.Failure("Empty response from $providerLabel")
            val usage = json.optJSONObject("usage")
            val inTok = usage?.optInt("prompt_tokens", estimateTokens(systemPrompt + userText)) ?: estimateTokens(systemPrompt + userText)
            val outTok = usage?.optInt("completion_tokens", estimateTokens(text)) ?: estimateTokens(text)
            return ProviderOutcome.Success(text, inTok, outTok, providerLabel, cleanModel)
        }
    }

    private fun callClaude(apiKey: String, model: String, systemPrompt: String, userText: String): ProviderOutcome {
        val cleanModel = model.trim().ifBlank { ProviderType.CLAUDE.defaultModel }
        val bodyJson = JSONObject().apply {
            put("model", cleanModel)
            put("max_tokens", 1024)
            put("system", systemPrompt)
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", userText)))
        }
        val req = Request.Builder()
            .url(claudeBaseUrl)
            .header("x-api-key", apiKey.trim())
            .header("anthropic-version", "2023-06-01")
            .post(bodyJson.toString().toRequestBody(jsonMedia))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return ProviderOutcome.Failure("HTTP ${resp.code} ${extractApiError(raw)}", resp.code)
            }
            val json = JSONObject(raw)
            val text = json.optJSONArray("content")
                ?.optJSONObject(0)
                ?.optString("text", "")
                .orEmpty()
            if (text.isBlank()) return ProviderOutcome.Failure("Empty response from Claude")
            val usage = json.optJSONObject("usage")
            val inTok = usage?.optInt("input_tokens", estimateTokens(systemPrompt + userText)) ?: estimateTokens(systemPrompt + userText)
            val outTok = usage?.optInt("output_tokens", estimateTokens(text)) ?: estimateTokens(text)
            return ProviderOutcome.Success(text, inTok, outTok, ProviderType.CLAUDE.label, cleanModel)
        }
    }

    private fun extractApiError(rawBody: String): String {
        val msg = runCatching {
            val obj = JSONObject(rawBody)
            obj.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
        return (msg ?: rawBody.take(120)).trim()
    }

    private fun estimateTokens(text: String): Int = (text.length / 4).coerceAtLeast(1)
}
