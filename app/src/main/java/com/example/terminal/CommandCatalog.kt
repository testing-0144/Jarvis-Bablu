package com.example.terminal

enum class CommandCategory(val label: String) {
    ALL("All"),
    JARVIS("Jarvis"),
    REA("REA"),
    REA_VIDEO("REA Video"),
    ECC("ECC"),
    PHONE("Phone & Files"),
    NETWORK("Network")
}

data class SuggestedCommand(
    val command: String,
    val title: String,
    val description: String,
    val category: CommandCategory,
    val autoRun: Boolean = true,
    val requiresPin: Boolean = false
)

data class NaturalLanguageCommandSuggestion(
    val command: String,
    val explanation: String,
    val source: String
)

object CommandCatalog {

    val allCommands: List<SuggestedCommand> = listOf(
        // Jarvis (openjarvis inspired)
        SuggestedCommand(
            command = "jarvis apitest",
            title = "Live API Test",
            description = "Gemini/LLM API realtime chal rahi hai ya nahi (latency + tokens) check karein",
            category = CommandCategory.JARVIS
        ),
        SuggestedCommand(
            command = "jarvis doctor",
            title = "Jarvis Doctor",
            description = "Voice, API keys, TTS, aur battery health check karein",
            category = CommandCategory.JARVIS
        ),
        SuggestedCommand(
            command = "jarvis skills",
            title = "Active Skills",
            description = "Jarvis, REA, REA Video aur ECC skills list dekhein",
            category = CommandCategory.JARVIS
        ),
        SuggestedCommand(
            command = "jarvis stats",
            title = "Token & Budget",
            description = "Monthly tokens aur remaining budget check karein",
            category = CommandCategory.JARVIS
        ),
        SuggestedCommand(
            command = "jarvis ask ",
            title = "Jarvis Quick Ask",
            description = "Terminal se seedha active LLM (Gemini) se sawaal poochein",
            category = CommandCategory.JARVIS,
            autoRun = false
        ),
        SuggestedCommand(
            command = "jarvis route ",
            title = "Check Brain Route",
            description = "Test karein koi command online ya offline kis parser par jayega",
            category = CommandCategory.JARVIS,
            autoRun = false
        ),

        // REA (morluto/rea inspired)
        SuggestedCommand(
            command = "rea apps",
            title = "Installed Apps List",
            description = "Phone ke installed apps aur package names dekhein",
            category = CommandCategory.REA
        ),
        SuggestedCommand(
            command = "rea inspect ",
            title = "Inspect App / APK",
            description = "App permissions, targetSdk & version check (e.g. rea inspect whatsapp)",
            category = CommandCategory.REA,
            autoRun = false
        ),
        SuggestedCommand(
            command = "rea repo https://github.com/open-jarvis/openjarvis",
            title = "Analyze OpenJarvis Repo",
            description = "GitHub repo ke files, stars, language aur install steps dekhein",
            category = CommandCategory.REA
        ),
        SuggestedCommand(
            command = "rea repo https://github.com/morluto/rea",
            title = "Analyze REA Repo",
            description = "morluto/rea repo ka stack aur structure inspect karein",
            category = CommandCategory.REA
        ),
        SuggestedCommand(
            command = "rea analyze ",
            title = "AI Code / Log Analyze",
            description = "Kisi error log ya code snippet ko AI se samjhein",
            category = CommandCategory.REA,
            autoRun = false
        ),

        // REA Video (JuneYaooo/rea-video inspired)
        SuggestedCommand(
            command = "rea-video check",
            title = "REA-Video Readiness",
            description = "Home Server URL, ffmpeg aur AI fallback status check karein",
            category = CommandCategory.REA_VIDEO
        ),
        SuggestedCommand(
            command = "rea-video ",
            title = "Video Breakdown",
            description = "Video URL ka lecture/chapter breakdown chalayein",
            category = CommandCategory.REA_VIDEO,
            autoRun = false
        ),

        // ECC (affaan-m/ECC Everything Claude Code inspired)
        SuggestedCommand(
            command = "ecc security",
            title = "ECC Security Audit",
            description = "Keystore keys, tool gates, aur permissions audit karein",
            category = CommandCategory.ECC
        ),
        SuggestedCommand(
            command = "ecc plan ",
            title = "ECC /plan",
            description = "Kisi naye feature ka step-by-step architecture plan banayein",
            category = CommandCategory.ECC,
            autoRun = false
        ),
        SuggestedCommand(
            command = "ecc review ",
            title = "ECC /code-review",
            description = "Code ya command ka bug & security review karwayein",
            category = CommandCategory.ECC,
            autoRun = false
        ),
        SuggestedCommand(
            command = "ecc tdd ",
            title = "ECC /tdd",
            description = "Feature ke unit tests aur edge cases generate karein",
            category = CommandCategory.ECC,
            autoRun = false
        ),

        // Phone & Sandbox Files
        SuggestedCommand(
            command = "sysinfo",
            title = "Phone System Info",
            description = "Device model, Android OS, CPU architecture dekhein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "meminfo",
            title = "RAM & Storage",
            description = "4 GB RAM free memory aur disk usage dekhein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "battery",
            title = "Battery Status",
            description = "Battery percentage, health aur charging state dekhein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "files",
            title = "SAF Folder Files",
            description = "Linked SAF folder ki files aur sizes list karein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "ls -la",
            title = "List Directory",
            description = "Current sandbox folder ki saari files dekhein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "pwd",
            title = "Current Folder",
            description = "Abhi kis directory mein hain uska path dekhein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "uname -a",
            title = "Kernel Version",
            description = "Android Linux kernel details print karein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "clear",
            title = "Clear Terminal",
            description = "Console screen clear karein",
            category = CommandCategory.PHONE
        ),
        SuggestedCommand(
            command = "help",
            title = "Show All Commands",
            description = "Sabhi built-in commands ki quick guide dekhein",
            category = CommandCategory.PHONE
        ),

        // Network
        SuggestedCommand(
            command = "netcheck",
            title = "Network & API Check",
            description = "Internet connectivity, DNS aur latency check karein",
            category = CommandCategory.NETWORK
        ),
        SuggestedCommand(
            command = "ping -c 3 8.8.8.8",
            title = "Live Ping Test",
            description = "Real-time 3 packet ping test run karein",
            category = CommandCategory.NETWORK
        )
    )

    fun filterSuggestions(category: CommandCategory, typed: String): List<SuggestedCommand> {
        val base = if (category == CommandCategory.ALL) {
            allCommands
        } else {
            allCommands.filter { it.category == category }
        }
        val q = typed.trim().lowercase()
        if (q.isBlank()) return base
        return base.filter { item ->
            item.command.lowercase().contains(q) ||
                item.title.lowercase().contains(q) ||
                item.description.lowercase().contains(q)
        }
    }

    fun suggestFromNaturalLanguageOffline(query: String): NaturalLanguageCommandSuggestion {
        val q = query.trim().lowercase()
        return when {
            q.isBlank() -> NaturalLanguageCommandSuggestion(
                command = "help",
                explanation = "Sabhi available commands aur unke kaam dekhne ke liye.",
                source = "Quick Guide"
            )
            q.contains("ram") || q.contains("memory") || q.contains("storage") || q.contains("space") ->
                NaturalLanguageCommandSuggestion(
                    command = "meminfo",
                    explanation = "Phone ki free/total RAM aur internal storage batata hai.",
                    source = "Local Helper"
                )
            q.contains("battery") || q.contains("charge") ->
                NaturalLanguageCommandSuggestion(
                    command = "battery",
                    explanation = "Battery level, temperature aur charging status check karta hai.",
                    source = "Local Helper"
                )
            q.contains("net") || q.contains("internet") || q.contains("wifi") || q.contains("ping") ->
                NaturalLanguageCommandSuggestion(
                    command = "netcheck",
                    explanation = "Internet connectivity aur DNS reachability check karta hai.",
                    source = "Local Helper"
                )
            q.contains("api") || q.contains("gemini") || q.contains("openai") || q.contains("claude") || q.contains("realtime") ->
                NaturalLanguageCommandSuggestion(
                    command = "jarvis apitest",
                    explanation = "Configured API key ko realtime ping karke response time aur token count verify karta hai.",
                    source = "Local Helper"
                )
            q.contains("doctor") || q.contains("health") || q.contains("status") || q.contains("jarvis") ->
                NaturalLanguageCommandSuggestion(
                    command = "jarvis doctor",
                    explanation = "Jarvis/Bablu ke voice, API key, TTS aur battery status ka full checkup karta hai.",
                    source = "Local Helper"
                )
            q.contains("video") || q.contains("youtube") || q.contains("lecture") || q.contains("rea-video") ->
                NaturalLanguageCommandSuggestion(
                    command = "rea-video https://example.com/lecture.mp4",
                    explanation = "Video URL ka summary/chapter breakdown karta hai (apna URL paste karein).",
                    source = "Local Helper"
                )
            q.contains("app") || q.contains("apk") || q.contains("permission") ->
                NaturalLanguageCommandSuggestion(
                    command = "rea apps",
                    explanation = "Phone par installed apps ki list dikhata hai; phir 'rea inspect <name>' se permissions dekhein.",
                    source = "Local Helper"
                )
            q.contains("github") || q.contains("repo") || q.contains("install") || q.contains("clone") ->
                NaturalLanguageCommandSuggestion(
                    command = "rea repo https://github.com/open-jarvis/openjarvis",
                    explanation = "GitHub repo inspect karke stack aur safe install commands batata hai.",
                    source = "Local Helper"
                )
            q.contains("security") || q.contains("audit") || q.contains("safe") ->
                NaturalLanguageCommandSuggestion(
                    command = "ecc security",
                    explanation = "ECC security audit: Keystore, permissions aur tool safety gates check karta hai.",
                    source = "Local Helper"
                )
            q.contains("plan") || q.contains("feature") || q.contains("banau") || q.contains("architecture") ->
                NaturalLanguageCommandSuggestion(
                    command = "ecc plan ${query.trim()}",
                    explanation = "ECC /plan workflow se step-by-step development plan banata hai.",
                    source = "Local Helper"
                )
            q.contains("review") || q.contains("bug") || q.contains("error") ->
                NaturalLanguageCommandSuggestion(
                    command = "rea analyze ${query.trim()}",
                    explanation = "Active LLM se error ya code analyze karwata hai.",
                    source = "Local Helper"
                )
            q.contains("file") || q.contains("folder") || q.contains("document") ->
                NaturalLanguageCommandSuggestion(
                    command = "files",
                    explanation = "Linked SAF folder ki files list karta hai.",
                    source = "Local Helper"
                )
            q.contains("token") || q.contains("budget") || q.contains("cost") ->
                NaturalLanguageCommandSuggestion(
                    command = "jarvis stats",
                    explanation = "Monthly token budget aur remaining quota dikhata hai.",
                    source = "Local Helper"
                )
            else -> NaturalLanguageCommandSuggestion(
                command = "jarvis ask ${query.trim()}",
                explanation = "Seedha Jarvis (active LLM) se terminal mein poochta hai.",
                source = "Local Helper"
            )
        }
    }
}
