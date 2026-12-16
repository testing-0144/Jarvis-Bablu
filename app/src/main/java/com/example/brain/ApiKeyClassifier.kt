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
        ProviderPreset("gemini", "Gemini", ProviderType.GEMINI, "", "gemini-2.5-flash"),
        ProviderPreset("openai", "OpenAI", ProviderType.OPENAI, "https://api.openai.com/v1", "gpt-4o-mini"),
        ProviderPreset("groq", "Groq", ProviderType.CUSTOM, "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
        ProviderPreset("openrouter", "OpenRouter", ProviderType.CUSTOM, "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
        ProviderPreset("claude", "Claude", ProviderType.CLAUDE, "", "claude-3-5-haiku-latest"),
        ProviderPreset("deepseek", "DeepSeek", ProviderType.CUSTOM, "https://api.deepseek.com/v1", "deepseek-chat"),
        ProviderPreset("xai", "xAI Grok", ProviderType.CUSTOM, "https://api.x.ai/v1", "grok-2-latest"),
        ProviderPreset("mistral", "Mistral", ProviderType.CUSTOM, "https://api.mistral.ai/v1", "mistral-small-latest"),
        ProviderPreset("together", "Together", ProviderType.CUSTOM, "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo")
    )

    private val envAssignRegex = Regex("^[A-Za-z_][A-Za-z0-9_]{1,40}=\\s*(.+)$")

    fun sanitizeKey(raw: String): String {
        var s = raw.trim()
            .trim('"', '\'', '`')
            .replace("\n", "")
            .replace("\r", "")
            .replace("\t", "")
            .trim()

        val envMatch = envAssignRegex.find(s)
        if (envMatch != null) {
            val lhs = s.substringBefore('=').uppercase()
            if (lhs.contains("KEY") || lhs.contains("TOKEN") || lhs.contains("SECRET") || lhs.contains("API")) {
                s = envMatch.groupValues[1].trim().trim('"', '\'', '`')
            }
        }

        if (s.startsWith("Authorization:", ignoreCase = true)) {
            s = s.substringAfter(':').trim()
        }
        if (s.startsWith("Bearer ", ignoreCase = true)) {
            s = s.substring(7).trim()
        }
        return s.trim('"', '\'', '`').trim()
    }

    fun detect(rawKey: String): DetectedProviderSpec? {
        val k = sanitizeKey(rawKey)
        if (k.isBlank()) return null
        return when {
            k.startsWith("AIza") -> DetectedProviderSpec(
                providerType = ProviderType.GEMINI,
                serviceName = "Google Gemini",
                defaultBaseUrl = "",
                defaultModel = "gemini-2.5-flash"
            )
            k.startsWith("sk-ant-") -> DetectedProviderSpec(
                providerType = ProviderType.CLAUDE,
                serviceName = "Anthropic Claude",
                defaultBaseUrl = "",
                defaultModel = "claude-3-5-haiku-latest"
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
            u.contains("generativelanguage.googleapis.com") -> "gemini-2.5-flash"
            else -> "local-model"
        }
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
            googleCloudTtsKey = sanitizeKey(rawKeys.googleCloudTtsKey)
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
