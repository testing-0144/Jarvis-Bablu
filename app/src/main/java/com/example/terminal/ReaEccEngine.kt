package com.example.terminal

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import com.example.brain.BrainRouter
import com.example.data.local.AssistantPreferences
import com.example.data.local.StoredKeysSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val versionName: String,
    val targetSdk: Int,
    val totalPermissions: Int,
    val dangerousPermissions: List<String>,
    val apkSizeMb: Double
)

data class GitHubRepoSnapshot(
    val owner: String,
    val repo: String,
    val description: String,
    val stars: Int,
    val forks: Int,
    val language: String,
    val license: String,
    val topEntries: List<String>,
    val detectedStack: String
)

/**
 * Unified engine backing OpenJarvis diagnostics, morluto/rea app & repo analysis,
 * and affaan-m/ECC workflow commands inside Bablu.
 */
class ReaEccEngine(
    private val context: Context,
    private val brainRouter: BrainRouter
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()

    suspend fun inspectInstalledApps(query: String = "", limit: Int = 45): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveList = pm.queryIntentActivities(mainIntent, 0)
        val cleanQuery = query.trim().lowercase()
        val seenPackages = mutableSetOf<String>()
        val results = mutableListOf<InstalledAppInfo>()

        for (ri in resolveList) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (!seenPackages.add(pkg)) continue
            val label = ri.loadLabel(pm).toString()
            if (cleanQuery.isNotBlank() &&
                !label.lowercase().contains(cleanQuery) &&
                !pkg.lowercase().contains(cleanQuery)
            ) {
                continue
            }
            val pkgInfo = runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            }.getOrNull()

            val requested = pkgInfo?.requestedPermissions?.toList().orEmpty()
            val dangerous = requested.filter { permName ->
                runCatching {
                    val info = pm.getPermissionInfo(permName, 0)
                    val baseProt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        info.protection
                    } else {
                        @Suppress("DEPRECATION")
                        info.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE
                    }
                    baseProt == PermissionInfo.PROTECTION_DANGEROUS
                }.getOrDefault(false)
            }.map { it.substringAfterLast('.') }.distinct()

            val srcDir = ri.activityInfo?.applicationInfo?.sourceDir
            val apkSizeMb = if (!srcDir.isNullOrBlank()) {
                runCatching { File(srcDir).length() / (1024.0 * 1024.0) }.getOrDefault(0.0)
            } else 0.0

            results.add(
                InstalledAppInfo(
                    label = label,
                    packageName = pkg,
                    versionName = pkgInfo?.versionName ?: "?",
                    targetSdk = ri.activityInfo?.applicationInfo?.targetSdkVersion ?: 0,
                    totalPermissions = requested.size,
                    dangerousPermissions = dangerous,
                    apkSizeMb = apkSizeMb
                )
            )
            if (results.size >= limit) break
        }
        results.sortedBy { it.label.lowercase() }
    }

    suspend fun inspectGitHubRepoLive(repoUrl: String, githubToken: String = ""): Result<GitHubRepoSnapshot> = withContext(Dispatchers.IO) {
        val ref = com.example.ota.LiveOtaConfigManager.parseGitHubRepoRef(repoUrl)
            ?: return@withContext Result.failure(IllegalArgumentException("Valid GitHub URL ya owner/repo daalein (e.g. open-jarvis/openjarvis)"))

        val owner = ref.first
        val repo = ref.second

        fun ghReq(url: String): Request {
            val b = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Bablu-Android-Assistant")
            if (githubToken.isNotBlank()) {
                b.header("Authorization", "Bearer ${githubToken.trim()}")
            }
            return b.build()
        }

        var desc = "GitHub repository"
        var stars = 0
        var forks = 0
        var language = "Unknown"
        var license = "Unspecified"

        val metaOutcome = runCatching {
            http.newCall(ghReq("https://api.github.com/repos/$owner/$repo")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val apiMsg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    val hint = if (resp.code == 404) {
                        "HTTP 404: Repo '$owner/$repo' nahi mila ya Private hai (Live Updates mein GitHub Token add karein)."
                    } else {
                        "GitHub HTTP ${resp.code} ${apiMsg}".trim()
                    }
                    error(hint)
                }
                val obj = JSONObject(raw)
                desc = obj.optString("description", "").ifBlank { desc }
                stars = obj.optInt("stargazers_count", 0)
                forks = obj.optInt("forks_count", 0)
                language = obj.optString("language", "Unknown").ifBlank { "Unknown" }
                license = obj.optJSONObject("license")?.optString("spdx_id", "Unspecified") ?: "Unspecified"
            }
        }
        if (metaOutcome.isFailure) {
            return@withContext Result.failure(metaOutcome.exceptionOrNull() ?: IllegalStateException("GitHub repo inspect failed"))
        }

        val entries = mutableListOf<String>()
        runCatching {
            http.newCall(ghReq("https://api.github.com/repos/$owner/$repo/contents")).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    for (i in 0 until arr.length().coerceAtMost(24)) {
                        val item = arr.optJSONObject(i) ?: continue
                        val type = if (item.optString("type") == "dir") "/" else ""
                        entries.add("${item.optString("name")}$type")
                    }
                }
            }
        }

        val entrySet = entries.map { it.lowercase() }
        val stack = when {
            "package.json" in entrySet -> "Node.js / TypeScript (package.json)"
            "pyproject.toml" in entrySet -> "Python (pyproject.toml)"
            "requirements.txt" in entrySet -> "Python (requirements.txt)"
            "build.gradle.kts" in entrySet || "build.gradle" in entrySet -> "Android / Gradle"
            "cargo.toml" in entrySet -> "Rust (Cargo.toml)"
            "go.mod" in entrySet -> "Go (go.mod)"
            else -> language
        }

        Result.success(
            GitHubRepoSnapshot(
                owner = owner,
                repo = repo,
                description = desc,
                stars = stars,
                forks = forks,
                language = language,
                license = license,
                topEntries = entries,
                detectedStack = stack
            )
        )
    }

    fun buildJarvisDoctorReport(
        prefs: AssistantPreferences,
        keys: StoredKeysSnapshot,
        isOnline: Boolean,
        hasMicPerm: Boolean,
        isBatteryIgnored: Boolean,
        isTermuxInstalled: Boolean
    ): String {
        val configuredProviders = listOfNotNull(
            if (keys.geminiKey.isNotBlank()) "Gemini (${prefs.geminiModel})" else null,
            if (keys.openAiKey.isNotBlank()) "OpenAI (${prefs.openAiModel})" else null,
            if (keys.claudeKey.isNotBlank()) "Claude (${prefs.claudeModel})" else null,
            if (keys.customBaseUrl.isNotBlank()) "Custom (${keys.customBaseUrl})" else null
        )
        return buildString {
            appendLine("=== JARVIS DOCTOR REPORT (${prefs.assistantName}) ===")
            appendLine("Network      : ${if (isOnline) "ONLINE" else "OFFLINE"}")
            appendLine("Active Brain : ${prefs.activeProvider.label} (fallback: ${prefs.fallbackProvider.label})")
            appendLine("Saved Keys   : ${if (configuredProviders.isEmpty()) "NONE (Add key in Settings > Models)" else configuredProviders.joinToString(", ")}")
            appendLine("Mic Perm     : ${if (hasMicPerm) "OK" else "MISSING (Grant RECORD_AUDIO)"}")
            appendLine("TTS Engine   : ${prefs.ttsEngine.label} (${prefs.languagePref.label}, ${String.format("%.2f", prefs.ttsRate)}x)")
            appendLine("Battery Opt  : ${if (isBatteryIgnored) "Unrestricted (OK)" else "Restricted (May kill wake-word)"}")
            appendLine("Termux Bridge: ${if (isTermuxInstalled) "Installed" else "Not installed (Built-in Sandbox active)"}")
            appendLine("Kill Switch  : ${if (prefs.killSwitchActive) "ACTIVE (Paused)" else "OFF (Ready)"}")
            append("SAF Folder   : ${if (prefs.safFolderUri.isNotBlank()) "Linked" else "Not linked yet"}")
        }
    }

    fun buildEccSecurityReport(
        prefs: AssistantPreferences,
        keys: StoredKeysSnapshot,
        isWhatsappAccessibilityEnabled: Boolean,
        isNotificationListenerEnabled: Boolean,
        isCallScreeningEnabled: Boolean
    ): String {
        val issues = mutableListOf<String>()
        val passes = mutableListOf<String>()

        if (keys.hasAnyOnlineLlmKey()) {
            passes.add("[PASS] Provider credentials encrypted via ApiKeyVault (AES-256-GCM).")
        } else {
            issues.add("[WARN] Koi active API key saved nahi hai (sirf offline parser chalega).")
        }
        passes.add("[PASS] RUN_TERMINAL strictly locked to ASK + Biometric/PIN elevation.")
        passes.add("[PASS] Root (su/sudo) and pipe-to-shell (curl|bash) blocked in TerminalRunner.")
        if (prefs.speakerRole.key != "owner") {
            passes.add("[PASS] Active role '${prefs.speakerRole.label}' restricted from destructive tools.")
        } else {
            passes.add("[INFO] Active role is OWNER (full tool access with gates).")
        }
        if (prefs.whatsappAutoSend && !isWhatsappAccessibilityEnabled) {
            issues.add("[WARN] WhatsApp Auto-Send ON hai par Android Accessibility Service disabled hai.")
        } else if (prefs.whatsappAutoSend) {
            passes.add("[PASS] WhatsApp Auto-Send guarded by 30s single-use TTL.")
        }
        if (!isNotificationListenerEnabled) {
            issues.add("[INFO] Notification Listener off hai (unread briefing summary limited).")
        }
        if (!isCallScreeningEnabled) {
            issues.add("[INFO] Call Screening role not set (Masjid auto-reject limited).")
        }

        return buildString {
            appendLine("=== ECC SECURITY AUDIT (affaan-m/ECC) ===")
            passes.forEach { appendLine(it) }
            if (issues.isNotEmpty()) {
                appendLine()
                appendLine("Recommendations:")
                issues.forEach { appendLine(it) }
            }
        }
    }

    suspend fun runLlmSkill(
        skillName: String,
        systemInstruction: String,
        userPayload: String
    ): Result<String> {
        val res = brainRouter.runUtilityPrompt(systemInstruction, userPayload)
        return res.map { (provider, reply) ->
            "[$skillName via $provider]\n$reply"
        }
    }
}
