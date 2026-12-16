package com.example.brain

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.BabluRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LocalVideoInfo(
    val displayName: String,
    val durationFormatted: String,
    val resolution: String,
    val bitrateKbps: Int,
    val mimeType: String
)

/**
 * Home-Server & Android-hybrid skills (openjarvis / rea-video Apache-2.0).
 * Runs heavy ffmpeg / audio models on the owner's Home Server URL when configured,
 * and cleanly falls back to on-device MediaMetadataRetriever + active LLM breakdown
 * when using a phone-only setup. Face recognition & dossiers remain strictly blocked.
 */
class HomeServerSkills(private val repository: BabluRepository) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun requestVideoBreakdown(videoUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanUrl = videoUrl.trim()
        if (cleanUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Video URL daalein."))
        }
        val lower = cleanUrl.lowercase()
        if (lower.contains("face") || lower.contains("dossier") || lower.contains("person_lookup")) {
            return@withContext Result.failure(
                SecurityException("Blocked by policy: Face recognition, person lookup, and dossier tasks are prohibited.")
            )
        }

        val keys = repository.keyVault.getSnapshot()
        val rawBase = keys.customBaseUrl.trim().trimEnd('/')
        if (rawBase.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Home Server URL configured nahi hai.")
            )
        }
        val base = normalizeUrl(rawBase)

        val payload = JSONObject().apply {
            put("video_url", cleanUrl)
            put("skill", "rea-video-breakdown")
            put("allow_face_recognition", false)
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())

        val reqBuilder = Request.Builder()
            .url("$base/v1/skills/video-breakdown")
            .post(payload)
        if (keys.customApiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${keys.customApiKey}")
        }

        runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Home server returned HTTP ${resp.code}")
                }
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                json?.optString("summary")?.takeIf { it.isNotBlank() } ?: raw.ifBlank { "Video breakdown queued on home server." }
            }
        }
    }

    fun extractLocalVideoMetadata(context: Context, uri: Uri): LocalVideoInfo {
        var displayName = "Selected Video"
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = c.getString(idx) ?: displayName
                }
            }
        }

        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "video/*"
        var durationMs = 0L
        var width = 0
        var height = 0
        var bitrateKbps = 0

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val bps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            bitrateKbps = bps / 1000
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        val totalSecs = (durationMs / 1000L).coerceAtLeast(0L)
        val mins = totalSecs / 60L
        val secs = totalSecs % 60L
        val durStr = if (durationMs > 0L) String.format("%02d:%02d", mins, secs) else "Unknown"
        val resStr = if (width > 0 && height > 0) "${width}x${height}" else "Unknown"

        return LocalVideoInfo(
            displayName = displayName,
            durationFormatted = durStr,
            resolution = resStr,
            bitrateKbps = bitrateKbps,
            mimeType = mime
        )
    }

    suspend fun analyzeVideoHybrid(
        context: Context,
        videoUrl: String,
        localVideoUri: Uri?,
        notesOrTopic: String,
        brainRouter: BrainRouter
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanUrl = videoUrl.trim()
        val combinedCheck = "$cleanUrl $notesOrTopic".lowercase()
        if (combinedCheck.contains("face") || combinedCheck.contains("dossier") || combinedCheck.contains("person_lookup")) {
            return@withContext Result.failure(
                SecurityException("Blocked by policy: Face recognition, person lookup, and dossier tasks are prohibited.")
            )
        }

        // 1. Try Home Server ffmpeg + rea-video first if URL + Home Server configured
        if (cleanUrl.isNotBlank() && repository.keyVault.getSnapshot().customBaseUrl.isNotBlank()) {
            val serverRes = requestVideoBreakdown(cleanUrl)
            if (serverRes.isSuccess) return@withContext serverRes
        }

        // 2. Inspect local video metadata via MediaMetadataRetriever if picked
        val localInfo = localVideoUri?.let { extractLocalVideoMetadata(context, it) }
        if (cleanUrl.isBlank() && localInfo == null) {
            return@withContext Result.failure(IllegalArgumentException("Video URL daalein ya phone se ek video select karein."))
        }

        val metaBlock = buildString {
            if (cleanUrl.isNotBlank()) appendLine("Video URL: $cleanUrl")
            if (localInfo != null) {
                appendLine("Local Video: ${localInfo.displayName}")
                appendLine("Duration: ${localInfo.durationFormatted} | Resolution: ${localInfo.resolution} | Bitrate: ${localInfo.bitrateKbps} kbps | MIME: ${localInfo.mimeType}")
            }
            if (notesOrTopic.isNotBlank()) appendLine("User focus/notes: $notesOrTopic")
        }

        val sysPrompt = """
You are REA-Video Breakdown Assistant inside Bablu (inspired by JuneYaooo/rea-video).
Respond concisely in Hinglish/English with structured sections:
1) Overview & Context
2) Suggested Chapter Breakdown / Study Plan
3) Key Actionable Takeaways
4) Home-Server ffmpeg Tip (if user wants deep audio transcription on PC).
Strictly refuse any face recognition or person identification. Be 100% honest: if you cannot directly stream the video bytes from URL, clearly say so and break down based on the provided URL/title/metadata.
        """.trimIndent()

        val aiRes = brainRouter.runUtilityPrompt(sysPrompt, metaBlock)
        aiRes.map { (provider, reply) ->
            buildString {
                if (localInfo != null) {
                    appendLine("[Local Video Metadata]")
                    appendLine("${localInfo.displayName} • ${localInfo.durationFormatted} • ${localInfo.resolution} • ${localInfo.bitrateKbps} kbps")
                    appendLine()
                }
                appendLine("[$provider REA-Video Breakdown]")
                append(reply)
            }
        }.recoverCatching { err ->
            if (localInfo != null) {
                buildString {
                    appendLine("[Local Video Metadata — Offline]")
                    appendLine("File: ${localInfo.displayName}")
                    appendLine("Duration: ${localInfo.durationFormatted}")
                    appendLine("Resolution: ${localInfo.resolution}")
                    appendLine("Bitrate: ${localInfo.bitrateKbps} kbps (${localInfo.mimeType})")
                    appendLine()
                    append("Note: AI breakdown ke liye Gemini key ya Home Server URL configure karein (${err.message}).")
                }
            } else {
                throw err
            }
        }
    }

    private fun normalizeUrl(raw: String): String {
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return raw
        }
        val local = raw.startsWith("localhost") || raw.startsWith("127.") || raw.startsWith("192.168.") || raw.startsWith("10.")
        return if (local) "http://$raw" else "https://$raw"
    }
}
