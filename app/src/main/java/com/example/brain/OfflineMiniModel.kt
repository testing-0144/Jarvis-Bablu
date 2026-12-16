package com.example.brain

import com.example.model.ToolName
import java.util.Locale
import kotlin.math.max

/**
 * Lightweight on-device semantic command classifier ("offline mini-model")
 * optimized for 4 GB RAM phones. Produces the exact JSON schema defined in
 * OFFLINE MINI-PROMPT without requiring network or multi-GB GGUF weights.
 */
object OfflineMiniModel {

    private data class IntentPrototype(
        val tool: ToolName,
        val keywords: Set<String>
    )

    private val prototypes = listOf(
        IntentPrototype(ToolName.CALL_CONTACT, setOf("call", "phone", "dial", "ring", "lagao", "milao")),
        IntentPrototype(ToolName.SEND_SMS, setOf("sms", "text", "message", "sandesh", "bhejo", "likho")),
        IntentPrototype(ToolName.OPEN_APP, setOf("open", "launch", "start", "kholo", "chalu", "app")),
        IntentPrototype(ToolName.SET_DND, setOf("dnd", "disturb", "silent", "shant", "quiet", "mute")),
        IntentPrototype(ToolName.SET_VOLUME, setOf("volume", "sound", "awaaz", "awaz", "torch", "flashlight", "light", "loud"))
    )

    fun inferTool(userCommand: String): Pair<ToolName?, Double> {
        val tokens = tokenize(userCommand)
        if (tokens.isEmpty()) return null to 0.0

        var bestTool: ToolName? = null
        var bestScore = 0.0

        for (proto in prototypes) {
            val hits = tokens.count { tok ->
                proto.keywords.any { kw ->
                    tok == kw || (tok.length >= 4 && kw.length >= 4 && (tok.startsWith(kw) || kw.startsWith(tok)))
                }
            }
            if (hits == 0) continue
            val score = hits.toDouble() / max(1.0, tokens.size * 0.45)
            if (score > bestScore) {
                bestScore = score
                bestTool = proto.tool
            }
        }

        return if (bestTool == null || bestScore < 0.35) {
            null to 0.0
        } else {
            bestTool to bestScore.coerceAtMost(0.99)
        }
    }

    fun inferToolJson(userCommand: String): String {
        val (bestTool, confidence) = inferTool(userCommand)
        if (bestTool == null) return """{"tool":"none"}"""
        val confStr = String.format(Locale.US, "%.2f", confidence)
        return """{"tool":"${bestTool.key}","confidence":"$confStr"}"""
    }

    fun synthesizeOfflineBriefing(
        assistantName: String,
        ownerName: String,
        locationLabel: String,
        tokensRemaining: Long,
        notifCount: Int,
        tasksDue: List<String>
    ): String {
        val tasksSummary = if (tasksDue.isEmpty()) {
            "Aaj koi scheduled task pending nahi hai."
        } else {
            "Scheduled tasks: ${tasksDue.joinToString(", ")}."
        }
        val notifPart = if (notifCount == 0) "Koi unread notification nahi hai." else "$notifCount notifications buffered hain."
        return "Subah bakhair $ownerName, main $assistantName bol raha hoon. Location mode $locationLabel par hai. $notifPart $tasksSummary Monthly budget mein $tokensRemaining tokens bache hain."
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase()
            .replace(Regex("[^a-z0-9\\u0900-\\u097F\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
}
