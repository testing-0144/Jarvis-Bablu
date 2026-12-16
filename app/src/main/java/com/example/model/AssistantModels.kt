package com.example.model

enum class AssistantMode(val key: String, val label: String, val description: String) {
    PROFESSIONAL("professional", "Professional", "Formal, structured, concise for office and client work."),
    FRIENDLY("friendly", "Friendly", "Warm, natural Hinglish, short spoken replies."),
    FRANK("frank", "Frank", "Direct, blunt, casual slang allowed (tone only)."),
    SILENT("silent", "Silent", "Text only. Never triggers voice output.")
}

enum class SpeakerRole(val key: String, val label: String) {
    OWNER("owner", "Owner"),
    FAMILY("family", "Family"),
    GUEST("guest", "Guest")
}

enum class LocationMode(val key: String, val label: String) {
    HOME("home", "Ghar"),
    MASJID("masjid", "Masjid"),
    OFFICE("office", "Office"),
    OUTSIDE("outside", "Bahar"),
    CUSTOM("custom", "Custom")
}

enum class ProviderType(
    val key: String,
    val label: String,
    val defaultModel: String,
    val costPer1kUsd: Double
) {
    GEMINI("gemini", "Gemini", "gemini-2.5-flash", 0.00035),
    OPENAI("openai", "OpenAI", "gpt-4o-mini", 0.0006),
    CLAUDE("claude", "Claude", "claude-3-5-haiku-latest", 0.0010),
    CUSTOM("custom", "Custom / Home Server", "local-model", 0.0)
}

enum class TtsEngine(val key: String, val label: String, val subtitle: String) {
    AUTO_REALISTIC("auto_realistic", "Auto Realtime Neural Voice", "Auto-selects best natural voice (ElevenLabs / OpenAI PCM / Gemini Neural / HD Local)"),
    GEMINI_NEURAL("gemini_neural", "Gemini Neural Voice", "Expressive Hindi/Hinglish voice via your Gemini API key"),
    OPENAI("openai", "OpenAI Realtime PCM", "gpt-4o-mini-tts low-latency streaming via OpenAI key"),
    ELEVENLABS("elevenlabs", "ElevenLabs Flash v2.5", "Ultra-low-latency streaming neural voice"),
    GOOGLE_CLOUD("google_cloud", "Google Cloud Neural2", "Uses your Google Cloud TTS key when online"),
    SYSTEM("system", "Android System TTS", "Offline Hindi / Urdu / Kannada / English voice packs")
}

enum class VoicePersona(
    val key: String,
    val label: String,
    val description: String,
    val openAiVoice: String,
    val geminiVoice: String,
    val elevenVoiceId: String,
    val systemPitch: Float
) {
    AOEDE("aoede", "Warm Natural", "Conversational warm Hinglish", "coral", "Aoede", "EXAVITQu4vr4xnSDxMaL", 1.02f),
    PUCK("puck", "Energetic Dost", "Lively, quick & friendly", "nova", "Puck", "21m00Tcm4TlvDq8ikWAM", 1.06f),
    KORE("kore", "Calm & Clear", "Crisp assistant studio tone", "sage", "Kore", "AZnzlk1XvdvUeBnXmlld", 1.0f),
    FENRIR("fenrir", "Deep Jarvis", "Deep calm commanding voice", "ash", "Fenrir", "pNInz6obpgDQGcFmaJgB", 0.92f)
}

enum class ToolPermissionMode(val key: String, val label: String) {
    ASK("ASK", "Ask first"),
    AUTO("AUTO", "Auto"),
    OFF("OFF", "Off")
}

enum class ToolName(
    val key: String,
    val label: String,
    val offlineCapable: Boolean,
    val defaultPermission: ToolPermissionMode,
    val requiresPinAlways: Boolean = false
) {
    CALL_CONTACT("call_contact", "Call Contact", true, ToolPermissionMode.ASK),
    SEND_SMS("send_sms", "Send SMS", true, ToolPermissionMode.ASK),
    SEND_WHATSAPP("send_whatsapp", "Send WhatsApp", false, ToolPermissionMode.ASK),
    OPEN_APP("open_app", "Open App", true, ToolPermissionMode.AUTO),
    SET_DND("set_dnd", "Set DND", true, ToolPermissionMode.AUTO),
    SEARCH_FILES("search_files", "Search Files", true, ToolPermissionMode.ASK),
    SEND_PHOTO("send_photo", "Send Photo", true, ToolPermissionMode.ASK),
    SET_RULE("set_rule", "Set Rule", false, ToolPermissionMode.ASK),
    GET_LOCATION_MODE("get_location_mode", "Get Location Mode", false, ToolPermissionMode.AUTO),
    SET_VOLUME("set_volume", "Set Volume / Torch", true, ToolPermissionMode.AUTO),
    READ_NOTIFICATIONS("read_notifications", "Read Notifications", false, ToolPermissionMode.ASK),
    RUN_TERMINAL("run_terminal", "Run Terminal", false, ToolPermissionMode.ASK, requiresPinAlways = true);

    companion object {
        fun fromKey(key: String): ToolName? = entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
    }
}

enum class OrbState(val label: String) {
    IDLE("Ready"),
    LISTENING("Sun raha hoon..."),
    THINKING("Soch raha hoon..."),
    SPEAKING("Bol raha hoon..."),
    OFFLINE("Offline Mode")
}

enum class OrbColorOption(val key: String, val label: String, val primaryHex: Long, val secondaryHex: Long) {
    CYAN("cyan", "Electric Cyan", 0xFF22D3EE, 0xFF0891B2),
    GOLD("gold", "Solar Gold", 0xFFF5B942, 0xFFB7791F),
    EMERALD("emerald", "Emerald Mint", 0xFF34D399, 0xFF059669),
    VIOLET("violet", "Aurora Indigo", 0xFF818CF8, 0xFF4F46E5)
}

enum class LauncherAliasPreset(val key: String, val displayName: String, val aliasClassName: String) {
    BABLU("bablu", "Bablu", "com.example.AliasBablu"),
    NOOR("noor", "Noor", "com.example.AliasNoor"),
    SATHI("sathi", "Sathi", "com.example.AliasSathi")
}

enum class LanguagePref(val key: String, val label: String, val bcp47: String) {
    AUTO("auto", "Auto Detect", "hi-IN"),
    ENGLISH("en", "English", "en-IN"),
    HINDI("hi", "Hindi (हिन्दी)", "hi-IN"),
    URDU("ur", "Urdu (اردو)", "ur-PK"),
    KANNADA("kn", "Kannada (ಕನ್ನಡ)", "kn-IN")
}
