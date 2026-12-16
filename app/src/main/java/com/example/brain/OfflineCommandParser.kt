package com.example.brain

import com.example.model.ToolName
import org.json.JSONObject

data class ParsedToolCall(
    val tool: ToolName,
    val args: Map<String, String>,
    val confirmText: String
)

data class OfflineParseResult(
    val reply: String,
    val toolCall: ParsedToolCall?
)

object OfflineCommandParser {

    fun parse(input: String, assistantName: String, ownerName: String): OfflineParseResult {
        val trimmed = input.trim()
        val lower = trimmed.lowercase()

        if (trimmed.isBlank()) {
            return OfflineParseResult("Dobara bolo?", null)
        }

        // Terminal requests must never execute via voice/offline implicitly; route as ASK
        if (lower.startsWith("run ") || lower.startsWith("terminal ")) {
            val cmd = trimmed.substringAfter(" ").trim()
            return OfflineParseResult(
                reply = "Terminal command run karne se pehle confirmation zaroori hai.",
                toolCall = ParsedToolCall(
                    tool = ToolName.RUN_TERMINAL,
                    args = mapOf("command" to cmd),
                    confirmText = "Run terminal command: `$cmd`?"
                )
            )
        }

        // DND
        if (lower.contains("dnd") || lower.contains("do not disturb") || lower.contains("silent mode")) {
            val enable = !(lower.contains("off") || lower.contains("band") || lower.contains("hatao") || lower.contains("disable"))
            return OfflineParseResult(
                reply = if (enable) "DND on kar raha hoon." else "DND off kar raha hoon.",
                toolCall = ParsedToolCall(
                    tool = ToolName.SET_DND,
                    args = mapOf("enable" to enable.toString()),
                    confirmText = if (enable) "Do Not Disturb on karun?" else "Do Not Disturb off karun?"
                )
            )
        }

        // Flashlight / Torch or Volume
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("light")) {
            val enable = !(lower.contains("off") || lower.contains("band"))
            return OfflineParseResult(
                reply = if (enable) "Flashlight on kar raha hoon." else "Flashlight off kar raha hoon.",
                toolCall = ParsedToolCall(
                    tool = ToolName.SET_VOLUME,
                    args = mapOf("torch" to enable.toString()),
                    confirmText = if (enable) "Flashlight on karun?" else "Flashlight off karun?"
                )
            )
        }

        if (lower.contains("volume") || lower.contains("awaaz") || lower.contains("awaz") || lower.contains("mute")) {
            val level = when {
                lower.contains("mute") || lower.contains("zero") || lower.contains("0") -> "0"
                lower.contains("full") || lower.contains("max") || lower.contains("100") -> "100"
                lower.contains("kam") || lower.contains("low") || lower.contains("down") -> "30"
                lower.contains("zyada") || lower.contains("up") || lower.contains("badhao") || lower.contains("high") -> "80"
                else -> Regex("\\d{1,3}").find(lower)?.value?.toIntOrNull()?.coerceIn(0, 100)?.toString() ?: "50"
            }
            return OfflineParseResult(
                reply = "Volume $level percent set kar raha hoon.",
                toolCall = ParsedToolCall(
                    tool = ToolName.SET_VOLUME,
                    args = mapOf("level" to level),
                    confirmText = "Volume $level% set karun?"
                )
            )
        }

        // Call contact
        if (lower.startsWith("call ") || lower.contains(" ko call") || lower.contains("call karo") || lower.contains("phone lagao")) {
            val target = extractTargetForCall(trimmed)
            if (target.isNotBlank()) {
                return OfflineParseResult(
                    reply = "$target ko call karun?",
                    toolCall = ParsedToolCall(
                        tool = ToolName.CALL_CONTACT,
                        args = mapOf("target" to target),
                        confirmText = "$target ko call karun?"
                    )
                )
            }
        }

        // WhatsApp
        if (lower.contains("whatsapp")) {
            val after = trimmed.replace(Regex("(?i)whatsapp|send|bhejo|message|msg|ko|par|pe"), " ")
                .trim().replace(Regex("\\s+"), " ")
            val parts = after.split(" ", limit = 2)
            val target = parts.getOrNull(0).orEmpty()
            val msg = parts.getOrNull(1).orEmpty()
            if (target.isNotBlank()) {
                return OfflineParseResult(
                    reply = "$target ko WhatsApp bhejun?",
                    toolCall = ParsedToolCall(
                        tool = ToolName.SEND_WHATSAPP,
                        args = mapOf("target" to target, "message" to msg.ifBlank { "Assalamu alaikum" }),
                        confirmText = "$target ko WhatsApp bhejun: \"${msg.ifBlank { "Assalamu alaikum" }}\"?"
                    )
                )
            }
        }

        // SMS
        if (lower.startsWith("sms ") || lower.contains("message bhejo") || lower.contains("send sms") || lower.contains("text ")) {
            val cleaned = trimmed
                .replace(Regex("(?i)^(send\\s+)?(sms|text)\\s+(to\\s+)?"), "")
                .replace(Regex("(?i)\\s*message bhejo\\s*"), " ")
                .trim()
            val parts = cleaned.split(Regex("\\s+"), limit = 2)
            val target = parts.getOrNull(0).orEmpty()
            val msg = parts.getOrNull(1).orEmpty().ifBlank { "Reached safely." }
            if (target.isNotBlank()) {
                return OfflineParseResult(
                    reply = "$target ko SMS bhejun?",
                    toolCall = ParsedToolCall(
                        tool = ToolName.SEND_SMS,
                        args = mapOf("target" to target, "message" to msg),
                        confirmText = "$target ko SMS bhejun: \"$msg\"?"
                    )
                )
            }
        }

        // Open app
        if (lower.startsWith("open ") || lower.contains(" kholo") || lower.contains("chalu karo")) {
            val appName = trimmed
                .replace(Regex("(?i)^open\\s+"), "")
                .replace(Regex("(?i)\\s*(kholo|chalu karo)$"), "")
                .trim()
            if (appName.isNotBlank()) {
                return OfflineParseResult(
                    reply = "$appName open kar raha hoon.",
                    toolCall = ParsedToolCall(
                        tool = ToolName.OPEN_APP,
                        args = mapOf("target" to appName),
                        confirmText = "$appName open karun?"
                    )
                )
            }
        }

        // Location mode query
        if (lower.contains("location mode") || lower.contains("kahan hoon")) {
            return OfflineParseResult(
                reply = "Current location mode check kar raha hoon.",
                toolCall = ParsedToolCall(
                    tool = ToolName.GET_LOCATION_MODE,
                    args = emptyMap(),
                    confirmText = "Location mode check karun?"
                )
            )
        }

        // Rule mode quick switch
        if (lower.contains("masjid mode") || lower.contains("namaz mode") || lower.contains("ghar rule") || lower.contains("office rule")) {
            val ruleTarget = when {
                lower.contains("masjid") || lower.contains("namaz") -> "Masjid"
                lower.contains("ghar") || lower.contains("home") -> "Ghar"
                else -> "Office"
            }
            return OfflineParseResult(
                reply = "$ruleTarget rule activate karun?",
                toolCall = ParsedToolCall(
                    tool = ToolName.SET_RULE,
                    args = mapOf("target" to ruleTarget),
                    confirmText = "$ruleTarget location rule apply karun?"
                )
            )
        }

        // Read notifications summary
        if (lower.contains("notification") && (lower.contains("read") || lower.contains("padho") || lower.contains("sunao") || lower.contains("summary"))) {
            return OfflineParseResult(
                reply = "Notifications check kar raha hoon.",
                toolCall = ParsedToolCall(
                    tool = ToolName.READ_NOTIFICATIONS,
                    args = emptyMap(),
                    confirmText = "Unread notifications summary padhun?"
                )
            )
        }

        // Search or summarize SAF files
        if (lower.contains("search file") || lower.contains("find file") || lower.contains("file dhundo") || lower.contains("files ") || lower.startsWith("summarize")) {
            val query = trimmed
                .replace(Regex("(?i)(search files?|find files?|file dhundo|summarize|summary|ka|ki|ke)"), " ")
                .trim()
                .replace(Regex("\\s+"), " ")
            val mode = if (lower.contains("summarize") || lower.contains("summary")) "summarize" else "search"
            return OfflineParseResult(
                reply = if (mode == "summarize") "File summarize kar raha hoon." else "Files search kar raha hoon.",
                toolCall = ParsedToolCall(
                    tool = ToolName.SEARCH_FILES,
                    args = mapOf("query" to query, "mode" to mode),
                    confirmText = if (query.isBlank()) "Indexed SAF folder mein files check karun?" else "\"$query\" files mein search karun?"
                )
            )
        }

        // Share photo via SAF
        if (lower.contains("share photo") || lower.contains("send photo") || lower.contains("photo bhejo") || lower.contains("photo share")) {
            val query = trimmed
                .replace(Regex("(?i)(share photo|send photo|photo bhejo|photo share|ka|ki|ke)"), " ")
                .trim()
                .replace(Regex("\\s+"), " ")
            return OfflineParseResult(
                reply = "Photo share chooser kholun?",
                toolCall = ParsedToolCall(
                    tool = ToolName.SEND_PHOTO,
                    args = mapOf("query" to query),
                    confirmText = if (query.isBlank()) "Latest photo share chooser open karun?" else "\"$query\" photo share karun?"
                )
            )
        }

        // Greetings / Identity offline
        if (lower.contains("namaste") || lower.contains("salam") || lower.contains("hello") || lower.contains("hi")) {
            return OfflineParseResult(
                reply = "Ji $ownerName, main $assistantName hoon. Bolo kya madad karun?",
                toolCall = null
            )
        }

        // Secondary Offline Mini-Model classification (4 GB RAM optimized)
        val (inferredTool, _) = OfflineMiniModel.inferTool(trimmed)

        if (inferredTool != null) {
            when (inferredTool) {
                ToolName.SET_DND -> {
                    val enable = !(lower.contains("off") || lower.contains("band") || lower.contains("hatao"))
                    return OfflineParseResult(
                        reply = if (enable) "DND mode on karun?" else "DND mode off karun?",
                        toolCall = ParsedToolCall(
                            tool = ToolName.SET_DND,
                            args = mapOf("enable" to enable.toString()),
                            confirmText = if (enable) "Do Not Disturb ON karein?" else "Do Not Disturb OFF karein?"
                        )
                    )
                }
                ToolName.SET_VOLUME -> {
                    val level = Regex("\\d{1,3}").find(lower)?.value?.toIntOrNull()?.coerceIn(0, 100)?.toString() ?: "50"
                    return OfflineParseResult(
                        reply = "Volume $level% set karun?",
                        toolCall = ParsedToolCall(
                            tool = ToolName.SET_VOLUME,
                            args = mapOf("level" to level),
                            confirmText = "Media volume $level% set karein?"
                        )
                    )
                }
                ToolName.CALL_CONTACT -> {
                    val guess = trimmed.replace(Regex("(?i)(call|phone|dial|ring|lagao|karo|baat|milao|please|ko)"), " ")
                        .trim().replace(Regex("\\s+"), " ")
                    if (guess.isNotBlank()) {
                        return OfflineParseResult(
                            reply = "$guess ko call karun?",
                            toolCall = ParsedToolCall(
                                tool = ToolName.CALL_CONTACT,
                                args = mapOf("target" to guess),
                                confirmText = "$guess ko call karein?"
                            )
                        )
                    }
                }
                ToolName.OPEN_APP -> {
                    val guess = trimmed.replace(Regex("(?i)(open|launch|start|kholo|chalu|karo|app)"), " ")
                        .trim().replace(Regex("\\s+"), " ")
                    if (guess.isNotBlank()) {
                        return OfflineParseResult(
                            reply = "$guess open karun?",
                            toolCall = ParsedToolCall(
                                tool = ToolName.OPEN_APP,
                                args = mapOf("target" to guess),
                                confirmText = "$guess app open karein?"
                            )
                        )
                    }
                }
                ToolName.SEND_SMS -> {
                    return OfflineParseResult(
                        reply = "Kis contact ko kya SMS bhejna hai? Example: 'SMS Ammi Reached safely'.",
                        toolCall = null
                    )
                }
                else -> Unit
            }
        }

        return OfflineParseResult(
            reply = "Abhi internet ya active API key nahi hai. Offline mode mein main call, SMS, open app, DND, volume/torch aur SAF file search/summary kar sakta hoon.",
            toolCall = null
        )
    }

    private fun extractTargetForCall(input: String): String {
        val patterns = listOf(
            Regex("(?i)^call\\s+(.+)$"),
            Regex("(?i)^(.+?)\\s+ko\\s+call.*$"),
            Regex("(?i)^(.+?)\\s+ko\\s+phone.*$")
        )
        for (p in patterns) {
            val m = p.find(input.trim())
            if (m != null) {
                return m.groupValues[1].trim()
            }
        }
        return ""
    }

    fun parseStructuredModelResponse(rawText: String): OfflineParseResult {
        val cleaned = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (cleaned.startsWith("{") && cleaned.endsWith("}")) {
            runCatching {
                val obj = JSONObject(cleaned)
                val reply = obj.optString("reply", "").ifBlank { "Ho jayega." }
                val toolObj = obj.optJSONObject("tool_call")
                if (toolObj != null) {
                    val toolKey = toolObj.optString("tool", "")
                    val tool = ToolName.fromKey(toolKey)
                    if (tool != null) {
                        val argsObj = toolObj.optJSONObject("args")
                        val args = mutableMapOf<String, String>()
                        if (argsObj != null) {
                            val keys = argsObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                args[k] = argsObj.optString(k, "")
                            }
                        }
                        val confirm = toolObj.optString("confirm_text", "").ifBlank {
                            "${tool.label} chalayein?"
                        }
                        return OfflineParseResult(reply, ParsedToolCall(tool, args, confirm))
                    }
                }
                return OfflineParseResult(reply, null)
            }
        }
        return OfflineParseResult(rawText.trim(), null)
    }
}
