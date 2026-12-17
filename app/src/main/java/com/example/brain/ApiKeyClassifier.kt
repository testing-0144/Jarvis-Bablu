package com.example.brain

import com.example.data.local.StoredKeysSnapshot
import com.example.model.ProviderType

data class DetectedProviderSpec(
    val providerType: ProviderType,
    val serviceName: String,
    val defaultBaseUrl: String,
    val defaultModel: String
)

data class ProviderPreset(
    val id: String,
    val label: String,
    val providerType: ProviderType,
    val baseUrl: String,
    val defaultModel: String
)

data class NormalizedProviderConfig(
    val activeProvider: ProviderType,
    val fallbackProvider: ProviderType,
    val geminiModel: String,
    val openAiModel: String,
    val claudeModel: String,
    val customModel: String,
    val keys: StoredKeysSnapshot,
    val detectedLabel: String?
)

object ApiKeyClassifier {

    val presets: List<ProviderPreset> = listOf(
        ProviderPreset("gemini", "Gemini", ProviderType.GEMINI, "", "gemini-3.8-flash"),
        ProviderPreset("openai", "OpenAI", ProviderType.OPENAI, "https://api.openai.com/v1", "gpt-4o-mini"),
        ProviderPreset("groq", "Groq", ProviderType.CUSTOM, "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
        ProviderPreset("openrouter", "OpenRouter", ProviderType.CUSTOM, "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
        ProviderPreset("claude", "Claude", ProviderType.CLAUDE, "", "claude-haiku-5-5"),
        ProviderPreset("deepseek", "DeepSeek", ProviderType.CUSTOM, "https://api.deepseek.com/v1", "deepseek-chat"),
        ProviderPreset("xai", "xAI Grok", ProviderType.CUSTOM, "https://api.x.ai/v1", "grok-2-latest"),
        ProviderPreset("mistral", "Mistral", ProviderType.CUSTOM, "https://api.mistral.ai/v1", "mistral-small-latest"),
        ProviderPreset("together", "Together", ProviderType.CUSTOM, "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo")
    )

    private val envAssignRegex = Regex("^[A-Za-z_][A-Za-z0-9_]{1,40}\\s*=\\s*(.+)$")
    private val embeddedKnownKeyRegex = Regex(
        "(?<![A-Za-z0-9_.-])(" +
            "AIza[0-9A-Za-z_-]{10,}|" +
            "AQ\\.[0-9A-Za-z_.-]{15,}|" +
            "sk-ant-[0-9A-Za-z_-]{10,}|" +
            "sk-or-(?:v1-)?[0-9A-Za-z_-]{10,}|" +
            "tgp_v1_[0-9A-Za-z_-]{10,}|" +
            "fw_[0-9A-Za-z_-]{10,}|" +
            "gsk_[0-9A-Za-z_-]{10,}|" +
            "xai-[0-9A-Za-z_-]{10,}|" +
            "pplx-[0-9A-Za-z_-]{10,}|" +
            "hf_[0-9A-Za-z_-]{10,}|" +
            "csk-[0-9A-Za-z_-]{10,}|" +
            "nvapi-[0-9A-Za-z_-]{10,}|" +
            "sk-(?:proj-|svcacct-)?[0-9A-Za-z_-]{10,}" +
            ")"
    )
    private val uuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun sanitizeKey(raw: String): String {
        var s = raw
            .replace("\u200B", "")
            .replace("\u200C", "")
            .replace("\u200D", "")
            .replace("\uFEFF", "")
            .replace("\u00AD", "")
            .replace("\u00A0", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .replace("\t", " ")
            .trim()
            .trim('"', '\'', '`', ',', ';')

        val envMatch = envAssignRegex.find(s)
        if (envMatch != null) {
            val lhs = s.substringBefore('=').uppercase()
            if (lhs.contains("KEY") || lhs.contains("TOKEN") || lhs.contains("SECRET") || lhs.contains("API")) {
                s = envMatch.groupValues[1].trim().trim('"', '\'', '`', ',', ';')
            }
        }

        if (s.startsWith("Authorization:", ignoreCase = true)) {
            s = s.substringAfter(':').trim()
        }
        if (s.startsWith("Bearer ", ignoreCase = true)) {
            s = s.substring(7).trim()
        }

        // If user pasted a sentence, JSON snippet, or URL (e.g. "My key: AIza..." or "...?key=AIza..."), extract the key token
        if (s.any { it.isWhitespace() || it == '=' || it == ':' || it == '/' || it == '?' }) {
            embeddedKnownKeyRegex.find(s)?.let { match ->
                return match.groupValues[1]
            }
        }

        return s.replace(Regex("\\s+"), "")
            .trim('"', '\'', '`', ',', ';')
    }

    fun detect(rawKey: String): DetectedProviderSpec? {
        val k = sanitizeKey(rawKey)
        if (k.isBlank()) return null
        return when {
            k.startsWith("AIza") -> DetectedProviderSpec(
                providerType = ProviderType.GEMINI,
                serviceName = "Google Gemini",
                defaultBaseUrl = "",
                defaultModel = "gemini-3.8-flash"
            )
            k.startsWith("AQ.") -> DetectedProviderSpec(
                providerType = ProviderType.GEMINI,
                serviceName = "Google Vertex Express (Gemini)",
                defaultBaseUrl = "https://aiplatform.googleapis.com",
                defaultModel = "gemini-3.8-flash"
            )
            k.startsWith("sk-ant-") -> DetectedProviderSpec(
                providerType = ProviderType.CLAUDE,
                serviceName = "Anthropic Claude",
                defaultBaseUrl = "",
                defaultModel = "claude-haiku-5-5"
            )
            k.startsWith("gsk_") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "Groq",
                defaultBaseUrl = "https://api.groq.com/openai/v1",
                defaultModel = "llama-3.3-70b-versatile"
            )
            k.startsWith("sk-or-") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "OpenRouter",
                defaultBaseUrl = "https://openrouter.ai/api/v1",
                defaultModel = "openai/gpt-4o-mini"
            )
            k.startsWith("tgp_v1_") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "Together AI",
                defaultBaseUrl = "https://api.together.xyz/v1",
                defaultModel = "meta-llama/Llama-3.3-70B-Instruct-Turbo"
            )
            k.startsWith("fw_") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "Fireworks AI",
                defaultBaseUrl = "https://api.fireworks.ai/inference/v1",
                defaultModel = "accounts/fireworks/models/llama-v3p3-70b-instruct"
            )
            k.startsWith("xai-") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "xAI Grok",
                defaultBaseUrl = "https://api.x.ai/v1",
                defaultModel = "grok-2-latest"
            )
            k.startsWith("pplx-") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "Perplexity",
                defaultBaseUrl = "https://api.perplexity.ai",
                defaultModel = "sonar"
            )
            k.startsWith("hf_") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "Hugging Face",
                defaultBaseUrl = "https://router.huggingface.co/v1",
                defaultModel = "meta-llama/Llama-3.1-8B-Instruct"
            )
            k.startsWith("csk-") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "Cerebras",
                defaultBaseUrl = "https://api.cerebras.ai/v1",
                defaultModel = "llama3.1-8b"
            )
            k.startsWith("nvapi-") -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "NVIDIA NIM",
                defaultBaseUrl = "https://integrate.api.nvidia.com/v1",
                defaultModel = "meta/llama-3.1-8b-instruct"
            )
            k.startsWith("sk-") -> DetectedProviderSpec(
                providerType = ProviderType.OPENAI,
                serviceName = "OpenAI",
                defaultBaseUrl = "https://api.openai.com/v1",
                defaultModel = "gpt-4o-mini"
            )
            uuidRegex.matches(k) -> DetectedProviderSpec(
                providerType = ProviderType.CUSTOM,
                serviceName = "SambaNova",
                defaultBaseUrl = "https://api.sambanova.ai/v1",
                defaultModel = "Meta-Llama-3.3-70B-Instruct"
            )
            else -> null
        }
    }

    fun inferBaseUrlForKey(rawKey: String): String? =
        detect(rawKey)?.defaultBaseUrl?.takeIf { it.isNotBlank() }

    fun inferDefaultModelForBaseUrl(baseUrl: String): String {
        val u = baseUrl.lowercase()
        return when {
            u.contains("api.groq.com") -> "llama-3.3-70b-versatile"
            u.contains("openrouter.ai") -> "openai/gpt-4o-mini"
            u.contains("api.x.ai") -> "grok-2-latest"
            u.contains("api.deepseek.com") -> "deepseek-chat"
            u.contains("api.mistral.ai") -> "mistral-small-latest"
            u.contains("api.together.xyz") -> "meta-llama/Llama-3.3-70B-Instruct-Turbo"
            u.contains("api.perplexity.ai") -> "sonar"
            u.contains("router.huggingface.co") -> "meta-llama/Llama-3.1-8B-Instruct"
            u.contains("api.cerebras.ai") -> "llama3.1-8b"
            u.contains("integrate.api.nvidia.com") -> "meta/llama-3.1-8b-instruct"
            u.contains("api.openai.com") -> "gpt-4o-mini"
            u.contains("generativelanguage.googleapis.com") -> "gemini-3.8-flash"
            else -> "local-model"
        }
    }

    /**
     * Estimates real USD cost based on the active API service & model's input/output rates (per 1K tokens).
     */
    fun estimateCostUsd(
        providerLabel: String,
        model: String,
        inputTokens: Int,
        outputTokens: Int
    ): Double {
        val p = providerLabel.lowercase()
        val m = model.lowercase()
        val (inPer1k, outPer1k) = when {
            p.contains("custom") || m.contains("local") || p.contains("offline") -> 0.0 to 0.0
            m.contains("gemini-2.5-pro") || m.contains("gemini-1.5-pro") -> 0.00125 to 0.00500
            m.contains("flash-lite") -> 0.000075 to 0.00030
            p.contains("gemini") || m.contains("gemini") -> 0.00015 to 0.00060
            m.contains("gpt-4o-mini") -> 0.00015 to 0.00060
            m.contains("gpt-4o") || m.contains("gpt-4.1") -> 0.00250 to 0.01000
            m.contains("claude-3-5-sonnet") || m.contains("claude-3-7") || m.contains("sonnet") -> 0.00300 to 0.01500
            p.contains("claude") || m.contains("haiku") -> 0.00080 to 0.00400
            p.contains("groq") -> 0.00059 to 0.00079
            p.contains("deepseek") || m.contains("deepseek") -> 0.00027 to 0.00110
            p.contains("xai") || m.contains("grok") -> 0.00200 to 0.01000
            p.contains("mistral") || m.contains("mistral") -> 0.00020 to 0.00060
            p.contains("cerebras") -> 0.00010 to 0.00010
            else -> 0.00040 to 0.00120
        }
        val inCost = (inputTokens.coerceAtLeast(0) / 1000.0) * inPer1k
        val outCost = (outputTokens.coerceAtLeast(0) / 1000.0) * outPer1k
        return inCost + outCost
    }

    /**
     * Normalizes keys regardless of which field the user pasted them into:
     * - Sanitizes quotes, newlines, "Bearer ", and ENV= prefixes
     * - Relocates misplaced prefix-identified keys (e.g. Gemini AIza... pasted in OpenAI/Custom box,
     *   or Groq gsk_... pasted in OpenAI box) to their right slot & auto-populates Base URL / Model.
     * - Selects an active provider that actually has valid credentials.
     */
    fun normalizeForSave(
        active: ProviderType,
        fallback: ProviderType,
        geminiModel: String,
        openAiModel: String,
        claudeModel: String,
        customModel: String,
        rawKeys: StoredKeysSnapshot
    ): NormalizedProviderConfig {
        var gemKey = sanitizeKey(rawKeys.geminiKey)
        var oaiKey = sanitizeKey(rawKeys.openAiKey)
        var cldKey = sanitizeKey(rawKeys.claudeKey)
        var cusUrl = rawKeys.customBaseUrl.trim().trim('"', '\'', '`')
        var cusKey = sanitizeKey(rawKeys.customApiKey)

        var gemMod = geminiModel.trim().ifBlank { ProviderType.GEMINI.defaultModel }
        var oaiMod = openAiModel.trim().ifBlank { ProviderType.OPENAI.defaultModel }
        var cldMod = claudeModel.trim().ifBlank { ProviderType.CLAUDE.defaultModel }
        var cusMod = customModel.trim().ifBlank { ProviderType.CUSTOM.defaultModel }

        var detectedLabel: String? = null
        var preferredByDetection: ProviderType? = null

        fun applyDetected(spec: DetectedProviderSpec, keyVal: String, clearSource: () -> Unit, wasFromCustomWithUrl: Boolean) {
            when (spec.providerType) {
                ProviderType.GEMINI -> {
                    if (gemKey.isBlank() || gemKey == keyVal) {
                        gemKey = keyVal
                        clearSource()
                        detectedLabel = spec.serviceName
                        preferredByDetection = ProviderType.GEMINI
                    }
                }
                ProviderType.CLAUDE -> {
                    if (cldKey.isBlank() || cldKey == keyVal) {
                        cldKey = keyVal
                        clearSource()
                        detectedLabel = spec.serviceName
                        preferredByDetection = ProviderType.CLAUDE
                    }
                }
                ProviderType.OPENAI -> {
                    if (!wasFromCustomWithUrl && (oaiKey.isBlank() || oaiKey == keyVal)) {
                        oaiKey = keyVal
                        clearSource()
                        detectedLabel = spec.serviceName
                        preferredByDetection = ProviderType.OPENAI
                    }
                }
                ProviderType.CUSTOM -> {
                    if (cusKey.isBlank() || cusKey == keyVal) {
                        cusKey = keyVal
                        clearSource()
                    }
                    if (cusUrl.isBlank()) {
                        cusUrl = spec.defaultBaseUrl
                    }
                    if (cusMod.isBlank() || cusMod == ProviderType.CUSTOM.defaultModel) {
                        cusMod = spec.defaultModel
                    }
                    detectedLabel = spec.serviceName
                    preferredByDetection = ProviderType.CUSTOM
                }
            }
        }

        // Check Gemini slot for misplaced key
        detect(gemKey)?.let { spec ->
            if (spec.providerType != ProviderType.GEMINI) {
                val k = gemKey
                applyDetected(spec, k, { gemKey = "" }, wasFromCustomWithUrl = false)
            }
        }

        // Check Claude slot for misplaced key
        detect(cldKey)?.let { spec ->
            if (spec.providerType != ProviderType.CLAUDE) {
                val k = cldKey
                applyDetected(spec, k, { cldKey = "" }, wasFromCustomWithUrl = false)
            }
        }

        // Check OpenAI slot for misplaced key (e.g. Groq gsk_, OpenRouter sk-or-, xAI xai-, Gemini AIza, Claude sk-ant-)
        detect(oaiKey)?.let { spec ->
            if (spec.providerType != ProviderType.OPENAI) {
                val k = oaiKey
                applyDetected(spec, k, { oaiKey = "" }, wasFromCustomWithUrl = false)
            }
        }

        // Check Custom slot (only re-route to Gemini/Claude/OpenAI if customBaseUrl is blank,
        // because users can pass custom keys starting with sk- to third-party custom servers)
        detect(cusKey)?.let { spec ->
            val hasCustomUrl = cusUrl.isNotBlank()
            if (spec.providerType == ProviderType.CUSTOM) {
                if (cusUrl.isBlank()) cusUrl = spec.defaultBaseUrl
                if (cusMod.isBlank() || cusMod == ProviderType.CUSTOM.defaultModel) {
                    cusMod = spec.defaultModel
                }
                detectedLabel = spec.serviceName
                preferredByDetection = ProviderType.CUSTOM
            } else if (!hasCustomUrl) {
                val k = cusKey
                applyDetected(spec, k, { cusKey = "" }, wasFromCustomWithUrl = false)
            }
        }

        if (cusUrl.isNotBlank() && (cusMod.isBlank() || cusMod == ProviderType.CUSTOM.defaultModel)) {
            val inferred = inferDefaultModelForBaseUrl(cusUrl)
            if (inferred != ProviderType.CUSTOM.defaultModel) {
                cusMod = inferred
            }
        }

        val normalizedKeys = StoredKeysSnapshot(
            geminiKey = gemKey,
            openAiKey = oaiKey,
            claudeKey = cldKey,
            customBaseUrl = cusUrl,
            customApiKey = cusKey,
            elevenLabsKey = sanitizeKey(rawKeys.elevenLabsKey),
            googleCloudTtsKey = sanitizeKey(rawKeys.googleCloudTtsKey),
            githubToken = sanitizeKey(rawKeys.githubToken)
        )

        val pred = preferredByDetection
        val resolvedActive = when {
            normalizedKeys.hasCredentialsFor(active) -> active
            pred != null && normalizedKeys.hasCredentialsFor(pred) -> pred
            else -> normalizedKeys.effectiveActiveProvider(active) ?: active
        }

        return NormalizedProviderConfig(
            activeProvider = resolvedActive,
            fallbackProvider = fallback,
            geminiModel = gemMod,
            openAiModel = oaiMod,
            claudeModel = cldMod,
            customModel = cusMod,
            keys = normalizedKeys,
            detectedLabel = detectedLabel
        )
    }
}
