package com.example.ota

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.data.local.ApiKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

private val Context.liveOtaStore: DataStore<Preferences> by preferencesDataStore(name = "bablu_live_ota")

data class DynamicOtaSkill(
    val id: String,
    val title: String,
    val triggerPhrase: String,
    val category: String = "Live Skill",
    val promptTemplate: String = "",
    val terminalCommand: String = "",
    val isRemote: Boolean = false
)

data class AppUpdateBanner(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val downloadUrl: String,
    val releaseNotes: String,
    val isUpdateAvailable: Boolean
)

data class RemoteModelConfig(
    val geminiModel: String = "",
    val geminiTtsModel: String = "",
    val geminiLiveModel: String = "",
    val openAiModel: String = "",
    val claudeModel: String = "",
    val customModel: String = ""
) {
    fun hasAnyOverride(): Boolean =
        geminiModel.isNotBlank() || geminiTtsModel.isNotBlank() || geminiLiveModel.isNotBlank() ||
            openAiModel.isNotBlank() || claudeModel.isNotBlank() || customModel.isNotBlank()
}

data class LiveOtaState(
    val manifestUrl: String = "",
    val releaseCheckUrl: String = "",
    val autoSyncOnLaunch: Boolean = true,
    val configVersion: Int = 1,
    val lastSyncedAtMs: Long = 0L,
    val lastSyncStatus: String = "Built-in live skills active (no remote URL set yet)",
    val livePromptAddendum: String = "",
    val dynamicSkills: List<DynamicOtaSkill> = defaultSeedSkills(),
    val remoteModels: RemoteModelConfig = RemoteModelConfig(),
    val availableUpdate: AppUpdateBanner? = null,
    val connectedRepoFullName: String = "",
    val connectedRepoVisibility: String = "",
    val connectedDefaultBranch: String = "",
    val connectedPushedAt: String = ""
)

fun defaultSeedSkills(): List<DynamicOtaSkill> = listOf(
    DynamicOtaSkill(
        id = "daily_standup",
        title = "Daily Hinglish Planner",
        triggerPhrase = "mera plan banao",
        category = "Productivity",
        promptTemplate = "User ke aaj ke top 3 priority tasks, time blocks aur focus reminders simple Hinglish bullets mein banao.",
        terminalCommand = "",
        isRemote = false
    ),
    DynamicOtaSkill(
        id = "phone_health",
        title = "Realtime Device Doctor",
        triggerPhrase = "phone health check",
        category = "System",
        promptTemplate = "",
        terminalCommand = "jarvis doctor",
        isRemote = false
    )
)

class LiveOtaConfigManager(
    private val context: Context,
    private val keyVault: ApiKeyVault? = null
) {

    companion object {
        const val DEFAULT_GITHUB_REPO = "testing-0144/Jarvis-Bablu"

        private val KEY_MANIFEST_URL = stringPreferencesKey("ota_manifest_url")
        private val KEY_RELEASE_URL = stringPreferencesKey("ota_release_url")
        private val KEY_AUTO_SYNC = booleanPreferencesKey("ota_auto_sync")
        private val KEY_CONFIG_VERSION = intPreferencesKey("ota_config_version")
        private val KEY_LAST_SYNC_MS = longPreferencesKey("ota_last_sync_ms")
        private val KEY_LAST_STATUS = stringPreferencesKey("ota_last_status")
        private val KEY_PROMPT_ADDENDUM = stringPreferencesKey("ota_prompt_addendum")
        private val KEY_SKILLS_JSON = stringPreferencesKey("ota_skills_json")
        private val KEY_MODELS_JSON = stringPreferencesKey("ota_models_json")
        private val KEY_UPDATE_JSON = stringPreferencesKey("ota_update_json")
        private val KEY_CONN_REPO = stringPreferencesKey("ota_conn_repo")
        private val KEY_CONN_VISIBILITY = stringPreferencesKey("ota_conn_visibility")
        private val KEY_CONN_BRANCH = stringPreferencesKey("ota_conn_branch")
        private val KEY_CONN_PUSHED_AT = stringPreferencesKey("ota_conn_pushed_at")

        private val ghWebRegex = Regex("""https?://github\.com/([^/\s]+)/([^/?#\s]+)(?:/(.*))?""", RegexOption.IGNORE_CASE)
        private val ghRawRegex = Regex("""https?://raw\.githubusercontent\.com/([^/\s]+)/([^/\s]+)/([^/\s]+)/(.+)""", RegexOption.IGNORE_CASE)
        private val ghApiRegex = Regex("""https?://api\.github\.com/repos/([^/\s]+)/([^/?#\s]+)(?:/(.*))?""", RegexOption.IGNORE_CASE)
        private val ghShortRegex = Regex("""^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$""")

        fun parseGitHubRepoRef(input: String): Pair<String, String>? {
            val trimmed = input.trim().trimEnd('/').removeSuffix(".git")
            if (trimmed.isBlank()) return null
            ghWebRegex.find(trimmed)?.let { m ->
                return m.groupValues[1] to m.groupValues[2].removeSuffix(".git")
            }
            ghRawRegex.find(trimmed)?.let { m ->
                return m.groupValues[1] to m.groupValues[2]
            }
            ghApiRegex.find(trimmed)?.let { m ->
                return m.groupValues[1] to m.groupValues[2]
            }
            ghShortRegex.find(trimmed)?.let { m ->
                return m.groupValues[1] to m.groupValues[2].removeSuffix(".git")
            }
            return null
        }

        fun normalizeManifestUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) return ""
            ghRawRegex.find(trimmed)?.let { return trimmed }

            val shortMatch = ghShortRegex.find(trimmed)
            if (shortMatch != null) {
                val owner = shortMatch.groupValues[1]
                val repo = shortMatch.groupValues[2].removeSuffix(".git")
                return "https://raw.githubusercontent.com/$owner/$repo/main/live-config.json"
            }

            val webMatch = ghWebRegex.find(trimmed) ?: return trimmed
            val owner = webMatch.groupValues[1]
            val repo = webMatch.groupValues[2].removeSuffix(".git")
            val rest = webMatch.groupValues[3].trim().trimStart('/')
            return when {
                rest.startsWith("blob/") -> {
                    val after = rest.removePrefix("blob/")
                    "https://raw.githubusercontent.com/$owner/$repo/$after"
                }
                rest.startsWith("raw/") -> {
                    val after = rest.removePrefix("raw/")
                    "https://raw.githubusercontent.com/$owner/$repo/$after"
                }
                rest.startsWith("tree/") -> {
                    val branch = rest.removePrefix("tree/").substringBefore('/').ifBlank { "main" }
                    "https://raw.githubusercontent.com/$owner/$repo/$branch/live-config.json"
                }
                rest.isBlank() -> {
                    "https://raw.githubusercontent.com/$owner/$repo/main/live-config.json"
                }
                else -> trimmed
            }
        }

        fun normalizeReleaseUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) return ""
            if (trimmed.contains("api.github.com/repos/", ignoreCase = true)) return trimmed

            val shortMatch = ghShortRegex.find(trimmed)
            if (shortMatch != null) {
                val owner = shortMatch.groupValues[1]
                val repo = shortMatch.groupValues[2].removeSuffix(".git")
                return "https://api.github.com/repos/$owner/$repo/releases/latest"
            }

            val rawMatch = ghRawRegex.find(trimmed)
            if (rawMatch != null) {
                return "https://api.github.com/repos/${rawMatch.groupValues[1]}/${rawMatch.groupValues[2]}/releases/latest"
            }

            val webMatch = ghWebRegex.find(trimmed) ?: return trimmed
            val owner = webMatch.groupValues[1]
            val repo = webMatch.groupValues[2].removeSuffix(".git")
            return "https://api.github.com/repos/$owner/$repo/releases/latest"
        }

        fun suggestUrlsForRepo(repoInput: String, branch: String = "main"): Pair<String, String>? {
            val ref = parseGitHubRepoRef(repoInput) ?: return null
            val b = branch.ifBlank { "main" }
            return "https://raw.githubusercontent.com/${ref.first}/${ref.second}/$b/live-config.json" to
                "https://api.github.com/repos/${ref.first}/${ref.second}/releases/latest"
        }

        fun isRemoteVersionNewer(remoteVersionName: String, remoteVersionCode: Int? = null): Boolean {
            if (remoteVersionCode != null && remoteVersionCode > 0) {
                return remoteVersionCode > BuildConfig.VERSION_CODE
            }
            val rParts = remoteVersionName.removePrefix("v").trim()
                .split(Regex("[^0-9]+"))
                .filter { it.isNotBlank() }
                .mapNotNull { it.toIntOrNull() }
            val lParts = BuildConfig.VERSION_NAME.removePrefix("v").trim()
                .split(Regex("[^0-9]+"))
                .filter { it.isNotBlank() }
                .mapNotNull { it.toIntOrNull() }
            if (rParts.isEmpty()) return false
            val maxLen = maxOf(rParts.size, lParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0 }
                val l = lParts.getOrElse(i) { 0 }
                if (r != l) return r > l
            }
            return false
        }

        fun sampleManifestTemplate(): String = """
            {
              "config_version": 2,
              "prompt_addendum": "Always address the owner respectfully and keep voice replies crisp.",
              "models": {
                "gemini": "gemini-3.8-flash",
                "gemini_tts": "gemini-3.8-flash-tts",
                "gemini_live": "models/gemini-3.8-live",
                "openai": "gpt-4o-mini",
                "claude": "claude-haiku-5-5"
              },
              "skills": [
                {
                  "id": "cricket_brief",
                  "title": "Quick Study Quiz",
                  "trigger_phrase": "quiz shuru karo",
                  "category": "Learning",
                  "prompt_template": "Ask 1 short interactive Hinglish quiz question on Android or AI and wait for the answer.",
                  "terminal_command": ""
                },
                {
                  "id": "net_diag",
                  "title": "Live Network Diagnostic",
                  "trigger_phrase": "network test chalao",
                  "category": "Network",
                  "prompt_template": "",
                  "terminal_command": "netcheck"
                }
              ],
              "app_update": {
                "latest_version_code": 2,
                "latest_version_name": "1.1.0",
                "download_url": "https://github.com/testing-0144/Jarvis-Bablu/releases/latest",
                "notes": "New UI & native capabilities"
              }
            }
        """.trimIndent()
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var latestStateCache: LiveOtaState = LiveOtaState()

    fun currentState(): LiveOtaState = latestStateCache

    val stateFlow: Flow<LiveOtaState> = context.liveOtaStore.data.map { p ->
        val rawSkills = p[KEY_SKILLS_JSON]
        val skills = if (rawSkills.isNullOrBlank()) {
            defaultSeedSkills()
        } else {
            parseSkillsJson(rawSkills)
        }
        val remoteModels = p[KEY_MODELS_JSON]?.takeIf { it.isNotBlank() }?.let { parseModelsJson(it) } ?: RemoteModelConfig()
        val updateBanner = p[KEY_UPDATE_JSON]?.takeIf { it.isNotBlank() }?.let { parseUpdateBannerJson(it) }
        LiveOtaState(
            manifestUrl = p[KEY_MANIFEST_URL].orEmpty(),
            releaseCheckUrl = p[KEY_RELEASE_URL].orEmpty(),
            autoSyncOnLaunch = p[KEY_AUTO_SYNC] ?: true,
            configVersion = p[KEY_CONFIG_VERSION] ?: 1,
            lastSyncedAtMs = p[KEY_LAST_SYNC_MS] ?: 0L,
            lastSyncStatus = p[KEY_LAST_STATUS] ?: "Built-in live skills active",
            livePromptAddendum = p[KEY_PROMPT_ADDENDUM].orEmpty(),
            dynamicSkills = skills,
            remoteModels = remoteModels,
            availableUpdate = updateBanner,
            connectedRepoFullName = p[KEY_CONN_REPO].orEmpty(),
            connectedRepoVisibility = p[KEY_CONN_VISIBILITY].orEmpty(),
            connectedDefaultBranch = p[KEY_CONN_BRANCH].orEmpty(),
            connectedPushedAt = p[KEY_CONN_PUSHED_AT].orEmpty()
        ).also { latestStateCache = it }
    }

    suspend fun getSnapshot(): LiveOtaState = stateFlow.first()

    suspend fun ensureDefaultRepoSeededIfUnset() {
        val isRobolectric = "robolectric".equals(android.os.Build.FINGERPRINT, ignoreCase = true)
        if (isRobolectric) return
        val cur = getSnapshot()
        if (cur.manifestUrl.isBlank() && cur.releaseCheckUrl.isBlank()) {
            val urls = suggestUrlsForRepo(DEFAULT_GITHUB_REPO) ?: return
            saveUrlsAndAutoSync(urls.first, urls.second, cur.autoSyncOnLaunch)
        }
    }

    suspend fun saveUrlsAndAutoSync(
        manifestUrl: String,
        releaseCheckUrl: String,
        autoSyncOnLaunch: Boolean
    ) {
        val normM = normalizeManifestUrl(manifestUrl)
        val normR = normalizeReleaseUrl(releaseCheckUrl)
        context.liveOtaStore.edit { p ->
            p[KEY_MANIFEST_URL] = normM
            p[KEY_RELEASE_URL] = normR
            p[KEY_AUTO_SYNC] = autoSyncOnLaunch
        }
    }

    suspend fun setLivePromptAddendum(addendum: String) {
        context.liveOtaStore.edit { p ->
            p[KEY_PROMPT_ADDENDUM] = addendum.trim()
            p[KEY_LAST_STATUS] = "Live prompt instructions updated on device"
        }
    }

    suspend fun upsertLocalSkill(skill: DynamicOtaSkill) {
        val current = getSnapshot().dynamicSkills.toMutableList()
        val idx = current.indexOfFirst { it.id.equals(skill.id, ignoreCase = true) }
        if (idx >= 0) {
            current[idx] = skill.copy(isRemote = false)
        } else {
            current.add(0, skill.copy(isRemote = false))
        }
        saveSkills(current, "Skill '${skill.title}' live active hai")
    }

    suspend fun deleteSkill(id: String) {
        val updated = getSnapshot().dynamicSkills.filterNot { it.id == id }
        saveSkills(updated, "Skill removed")
    }

    private suspend fun saveSkills(skills: List<DynamicOtaSkill>, status: String) {
        val arr = JSONArray()
        skills.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("trigger_phrase", s.triggerPhrase)
                put("category", s.category)
                put("prompt_template", s.promptTemplate)
                put("terminal_command", s.terminalCommand)
                put("is_remote", s.isRemote)
            })
        }
        context.liveOtaStore.edit { p ->
            p[KEY_SKILLS_JSON] = arr.toString()
            p[KEY_LAST_STATUS] = status
        }
    }

    private data class GitHubRepoMeta(
        val fullName: String,
        val defaultBranch: String,
        val visibility: String,
        val pushedAt: String
    )

    suspend fun syncNow(
        manifestUrlOverride: String? = null,
        releaseUrlOverride: String? = null,
        githubTokenOverride: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cur = getSnapshot()
        val rawM = (manifestUrlOverride ?: cur.manifestUrl).trim()
        val rawR = (releaseUrlOverride ?: cur.releaseCheckUrl).trim()
        val mUrl = normalizeManifestUrl(rawM)
        val rUrl = normalizeReleaseUrl(rawR)
        if (mUrl.isBlank() && rUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Manifest JSON URL ya GitHub Repo URL daalein."))
        }

        val token = (githubTokenOverride ?: keyVault?.getSnapshot()?.githubToken.orEmpty()).trim()

        val summaries = mutableListOf<String>()
        var nextVersion = cur.configVersion
        var nextAddendum = cur.livePromptAddendum
        var nextSkills = cur.dynamicSkills
        var nextModels = cur.remoteModels
        var nextUpdate = cur.availableUpdate
        var connRepo = cur.connectedRepoFullName
        var connVis = cur.connectedRepoVisibility
        var connBranch = cur.connectedDefaultBranch
        var connPushed = cur.connectedPushedAt

        val repoRef = parseGitHubRepoRef(mUrl) ?: parseGitHubRepoRef(rUrl)
        var repoMeta: GitHubRepoMeta? = null
        var repoProbeError: String? = null

        if (repoRef != null && (mUrl.contains("github", ignoreCase = true) || rUrl.contains("github", ignoreCase = true))) {
            val metaRes = fetchGitHubRepoMeta(repoRef.first, repoRef.second, token)
            metaRes.onSuccess { meta ->
                repoMeta = meta
                connRepo = meta.fullName
                connVis = meta.visibility
                connBranch = meta.defaultBranch
                connPushed = meta.pushedAt
                summaries.add("GitHub ${meta.fullName} (${meta.visibility}) linked")
            }.onFailure { err ->
                repoProbeError = err.message
            }
        }

        var manifestError: String? = null
        if (mUrl.isNotBlank()) {
            val res = fetchManifestWithGitHubFallback(mUrl, repoRef, repoMeta, token)
            if (res.isSuccess) {
                val json = res.getOrThrow()
                nextVersion = json.optInt("config_version", cur.configVersion)
                if (json.has("prompt_addendum")) {
                    nextAddendum = json.optString("prompt_addendum", "").trim()
                }
                json.optJSONObject("models")?.let { mObj ->
                    nextModels = parseModelsJson(mObj.toString())
                }
                val remoteArr = json.optJSONArray("skills")
                if (remoteArr != null) {
                    val remoteSkills = mutableListOf<DynamicOtaSkill>()
                    for (i in 0 until remoteArr.length()) {
                        val obj = remoteArr.optJSONObject(i) ?: continue
                        val title = obj.optString("title", "").trim()
                        if (title.isBlank()) continue
                        val id = obj.optString("id", "").trim().ifBlank { "remote_${i + 1}" }
                        remoteSkills.add(
                            DynamicOtaSkill(
                                id = id,
                                title = title,
                                triggerPhrase = obj.optString("trigger_phrase", "").trim(),
                                category = obj.optString("category", "Remote OTA").trim(),
                                promptTemplate = obj.optString("prompt_template", "").trim(),
                                terminalCommand = obj.optString("terminal_command", "").trim(),
                                isRemote = true
                            )
                        )
                    }
                    val localOnly = cur.dynamicSkills.filter { !it.isRemote && remoteSkills.none { r -> r.id == it.id } }
                    nextSkills = remoteSkills + localOnly
                }
                json.optJSONObject("app_update")?.let { upd ->
                    val latestCode = upd.optInt("latest_version_code", BuildConfig.VERSION_CODE)
                    val latestName = upd.optString("latest_version_name", BuildConfig.VERSION_NAME)
                    val dlUrl = upd.optString("download_url", "").trim()
                    val notes = upd.optString("notes", "").trim()
                    nextUpdate = AppUpdateBanner(
                        latestVersionName = latestName,
                        latestVersionCode = latestCode,
                        downloadUrl = dlUrl,
                        releaseNotes = notes,
                        isUpdateAvailable = latestCode > BuildConfig.VERSION_CODE && dlUrl.isNotBlank()
                    )
                }
                val modelTag = if (nextModels.hasAnyOverride()) " + live models" else ""
                summaries.add("Config v$nextVersion synced (${nextSkills.size} live skills$modelTag)")
            } else {
                manifestError = res.exceptionOrNull()?.message ?: "Manifest fetch failed"
            }
        }

        var releaseCheckedOk = false
        var releaseError: String? = null
        if (rUrl.isNotBlank()) {
            val rRes = fetchReleaseWithFallback(rUrl, repoRef, token)
            if (rRes.isSuccess) {
                releaseCheckedOk = true
                val obj = rRes.getOrThrow()
                val parsedUpdate = parseReleaseJson(obj)
                if (parsedUpdate != null) {
                    nextUpdate = parsedUpdate
                    summaries.add(
                        if (parsedUpdate.isUpdateAvailable) {
                            "New app release ${parsedUpdate.latestVersionName} available"
                        } else {
                            "App up to date (${BuildConfig.VERSION_NAME})"
                        }
                    )
                } else {
                    summaries.add("No published APK release yet")
                }
            } else {
                releaseError = rRes.exceptionOrNull()?.message
            }
        }

        // Only fail if neither manifest nor GitHub repo nor release endpoint succeeded
        if (manifestError != null && repoMeta == null && !releaseCheckedOk) {
            val reason = when {
                repoProbeError != null && repoRef != null ->
                    "GitHub '${repoRef.first}/${repoRef.second}' connect nahi ho paya ($repoProbeError). Private repo ho toh GitHub Token (ghp_...) add karein."
                manifestError.contains("404") ->
                    "HTTP 404 — File/Repo URL check karein (ya private repo ke liye GitHub Token add karein)."
                else -> manifestError
            }
            recordSyncStatus("Sync failed: $reason")
            return@withContext Result.failure(IllegalStateException(reason))
        }

        if (manifestError != null && repoMeta != null) {
            summaries.add("live-config.json repo par abhi missing hai (neeche 'Push live-config.json' se create kar sakte hain)")
        } else if (releaseError != null && !releaseCheckedOk && summaries.isEmpty()) {
            recordSyncStatus("Sync failed: $releaseError")
            return@withContext Result.failure(IllegalStateException(releaseError))
        }

        val now = System.currentTimeMillis()
        val finalMsg = summaries.joinToString(" • ").ifBlank { "Synced cleanly" }
        context.liveOtaStore.edit { p ->
            if (manifestUrlOverride != null) p[KEY_MANIFEST_URL] = mUrl
            if (releaseUrlOverride != null) p[KEY_RELEASE_URL] = rUrl
            p[KEY_CONFIG_VERSION] = nextVersion
            p[KEY_LAST_SYNC_MS] = now
            p[KEY_LAST_STATUS] = finalMsg
            p[KEY_PROMPT_ADDENDUM] = nextAddendum
            p[KEY_CONN_REPO] = connRepo
            p[KEY_CONN_VISIBILITY] = connVis
            p[KEY_CONN_BRANCH] = connBranch
            p[KEY_CONN_PUSHED_AT] = connPushed
            val arr = JSONArray()
            nextSkills.forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("trigger_phrase", s.triggerPhrase)
                    put("category", s.category)
                    put("prompt_template", s.promptTemplate)
                    put("terminal_command", s.terminalCommand)
                    put("is_remote", s.isRemote)
                })
            }
            p[KEY_SKILLS_JSON] = arr.toString()
            p[KEY_MODELS_JSON] = modelsToJson(nextModels).toString()
            if (nextUpdate != null) {
                p[KEY_UPDATE_JSON] = JSONObject().apply {
                    put("latest_version_name", nextUpdate.latestVersionName)
                    put("latest_version_code", nextUpdate.latestVersionCode)
                    put("download_url", nextUpdate.downloadUrl)
                    put("release_notes", nextUpdate.releaseNotes)
                    put("is_update_available", nextUpdate.isUpdateAvailable)
                }.toString()
            }
        }
        latestStateCache = cur.copy(
            manifestUrl = if (manifestUrlOverride != null) mUrl else cur.manifestUrl,
            releaseCheckUrl = if (releaseUrlOverride != null) rUrl else cur.releaseCheckUrl,
            configVersion = nextVersion,
            lastSyncedAtMs = now,
            lastSyncStatus = finalMsg,
            livePromptAddendum = nextAddendum,
            dynamicSkills = nextSkills,
            remoteModels = nextModels,
            availableUpdate = nextUpdate,
            connectedRepoFullName = connRepo,
            connectedRepoVisibility = connVis,
            connectedDefaultBranch = connBranch,
            connectedPushedAt = connPushed
        )
        Result.success(finalMsg)
    }

    suspend fun pushLiveConfigToGitHub(
        repoOrManifestInput: String,
        tokenOverride: String = "",
        customJson: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val ref = parseGitHubRepoRef(repoOrManifestInput)
            ?: return@withContext Result.failure(IllegalArgumentException("Valid GitHub repo daalein (e.g. owner/repo ya https://github.com/owner/repo)."))
        val token = tokenOverride.trim().ifBlank { keyVault?.getSnapshot()?.githubToken.orEmpty().trim() }
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("GitHub par live-config.json push karne ke liye GitHub Personal Access Token (Contents: Read & Write) daalein."))
        }

        val owner = ref.first
        val repo = ref.second
        val metaRes = fetchGitHubRepoMeta(owner, repo, token)
        if (metaRes.isFailure) {
            return@withContext Result.failure(IllegalStateException("Repo access failed: ${metaRes.exceptionOrNull()?.message}"))
        }
        val branch = metaRes.getOrThrow().defaultBranch.ifBlank { "main" }

        val cur = getSnapshot()
        val payloadJson = customJson?.trim()?.takeIf { it.isNotBlank() } ?: buildCurrentManifestJson(cur)
        val contentsUrl = "https://api.github.com/repos/$owner/$repo/contents/live-config.json"

        var existingSha: String? = null
        runCatching {
            val getReq = buildGitHubRequest("$contentsUrl?ref=$branch", token).build()
            http.newCall(getReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val existing = JSONObject(resp.body?.string().orEmpty())
                    existingSha = existing.optString("sha").takeIf { it.isNotBlank() }
                }
            }
        }

        val encodedContent = Base64.encodeToString(payloadJson.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        val putBody = JSONObject().apply {
            put("message", "Update Bablu live-config.json from Android app")
            put("content", encodedContent)
            put("branch", branch)
            if (existingSha != null) put("sha", existingSha)
        }
        val putReq = buildGitHubRequest(contentsUrl, token)
            .put(putBody.toString().toRequestBody(jsonMedia))
            .build()

        http.newCall(putReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull()?.ifBlank { "HTTP ${resp.code}" } ?: "HTTP ${resp.code}"
                return@withContext Result.failure(IllegalStateException("GitHub push fail ($msg). Token mein 'Contents: Read & Write' permission check karein."))
            }
        }

        val rawUrl = "https://raw.githubusercontent.com/$owner/$repo/$branch/live-config.json"
        val relUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
        syncNow(manifestUrlOverride = rawUrl, releaseUrlOverride = relUrl, githubTokenOverride = token)
        Result.success("live-config.json pushed to $owner/$repo ($branch) & synced!")
    }

    private fun buildCurrentManifestJson(state: LiveOtaState): String {
        val root = JSONObject()
        root.put("config_version", state.configVersion + 1)
        root.put(
            "prompt_addendum",
            state.livePromptAddendum.ifBlank { "Always reply clearly in warm Hinglish." }
        )
        root.put("models", modelsToJson(state.remoteModels))
        val arr = JSONArray()
        state.dynamicSkills.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("trigger_phrase", s.triggerPhrase)
                put("category", s.category)
                put("prompt_template", s.promptTemplate)
                put("terminal_command", s.terminalCommand)
            })
        }
        root.put("skills", arr)
        root.put("app_update", JSONObject().apply {
            put("latest_version_code", BuildConfig.VERSION_CODE)
            put("latest_version_name", BuildConfig.VERSION_NAME)
            put("download_url", "https://github.com/${state.connectedRepoFullName.ifBlank { DEFAULT_GITHUB_REPO }}/releases/latest")
            put("notes", "Bablu OTA Config")
        })
        return root.toString(2)
    }

    private fun modelsToJson(models: RemoteModelConfig): JSONObject = JSONObject().apply {
        put("gemini", models.geminiModel.ifBlank { "gemini-3.8-flash" })
        put("gemini_tts", models.geminiTtsModel.ifBlank { "gemini-3.8-flash-tts" })
        put("gemini_live", models.geminiLiveModel.ifBlank { "models/gemini-3.8-live" })
        put("openai", models.openAiModel.ifBlank { "gpt-4o-mini" })
        put("claude", models.claudeModel.ifBlank { "claude-haiku-5-5" })
        if (models.customModel.isNotBlank()) put("custom", models.customModel)
    }

    private fun buildGitHubRequest(url: String, token: String, acceptHeader: String = "application/vnd.github+json"): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", acceptHeader)
            .header("User-Agent", "Bablu-Android-OTA")
        if (token.isNotBlank() && (url.contains("api.github.com", ignoreCase = true) || url.contains("githubusercontent.com", ignoreCase = true) || url.contains("github.com", ignoreCase = true))) {
            builder.header("Authorization", "Bearer $token")
        }
        return builder
    }

    private fun fetchGitHubRepoMeta(owner: String, repo: String, token: String): Result<GitHubRepoMeta> = runCatching {
        val req = buildGitHubRequest("https://api.github.com/repos/$owner/$repo", token).build()
        http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull()?.ifBlank { "HTTP ${resp.code}" } ?: "HTTP ${resp.code}"
                error("HTTP ${resp.code} ($msg)")
            }
            val obj = JSONObject(raw)
            GitHubRepoMeta(
                fullName = obj.optString("full_name", "$owner/$repo"),
                defaultBranch = obj.optString("default_branch", "main").ifBlank { "main" },
                visibility = if (obj.optBoolean("private", false)) "Private" else "Public",
                pushedAt = obj.optString("pushed_at", "").take(10)
            )
        }
    }

    private fun fetchManifestWithGitHubFallback(
        primaryUrl: String,
        repoRef: Pair<String, String>?,
        repoMeta: GitHubRepoMeta?,
        token: String
    ): Result<JSONObject> {
        val firstAttempt = fetchJson(primaryUrl, token)
        if (firstAttempt.isSuccess || repoRef == null) return firstAttempt

        val (owner, repo) = repoRef
        val branches = listOfNotNull(repoMeta?.defaultBranch, "main", "master").distinct()
        val rawMatch = ghRawRegex.find(primaryUrl)
        val requestedFile = rawMatch?.groupValues?.getOrNull(4)?.trimStart('/') ?: "live-config.json"
        val files = listOf(requestedFile, "live-config.json", "bablu-live.json", "bablu.json").distinct()

        for (branch in branches) {
            for (file in files) {
                val apiContentsUrl = "https://api.github.com/repos/$owner/$repo/contents/$file?ref=$branch"
                val apiTry = fetchJson(apiContentsUrl, token, acceptHeader = "application/vnd.github.raw")
                if (apiTry.isSuccess) return apiTry

                val rawCandidate = "https://raw.githubusercontent.com/$owner/$repo/$branch/$file"
                if (rawCandidate != primaryUrl) {
                    val rawTry = fetchJson(rawCandidate, token)
                    if (rawTry.isSuccess) return rawTry
                }
            }
        }
        return firstAttempt
    }

    private fun fetchReleaseWithFallback(
        primaryUrl: String,
        repoRef: Pair<String, String>?,
        token: String
    ): Result<JSONObject> {
        val first = fetchJson(primaryUrl, token)
        if (first.isSuccess) return first

        if (repoRef != null && primaryUrl.contains("/releases/latest", ignoreCase = true)) {
            val listUrl = "https://api.github.com/repos/${repoRef.first}/${repoRef.second}/releases?per_page=1"
            val listRes = runCatching {
                val req = buildGitHubRequest(listUrl, token).build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    if (arr.length() > 0) arr.getJSONObject(0) else JSONObject()
                }
            }
            if (listRes.isSuccess) return listRes
        }
        return first
    }

    fun openReleaseDownloadUrl(url: String): Boolean {
        val clean = url.trim()
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            return false
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun matchTriggerSkill(userText: String, skills: List<DynamicOtaSkill>): DynamicOtaSkill? {
        val lower = userText.trim().lowercase()
        if (lower.isBlank()) return null
        return skills.firstOrNull { skill ->
            val trig = skill.triggerPhrase.trim().lowercase()
            trig.isNotBlank() && (lower == trig || lower.contains(trig))
        }
    }

    private suspend fun recordSyncStatus(status: String) {
        context.liveOtaStore.edit { p -> p[KEY_LAST_STATUS] = status }
    }

    private fun fetchJson(
        url: String,
        token: String = "",
        acceptHeader: String = "application/json"
    ): Result<JSONObject> = runCatching {
        val req = buildGitHubRequest(url, token, acceptHeader).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val raw = resp.body?.string().orEmpty()
            JSONObject(raw)
        }
    }

    private fun parseReleaseJson(obj: JSONObject): AppUpdateBanner? {
        if (obj.has("latest_version_code")) {
            val code = obj.optInt("latest_version_code", BuildConfig.VERSION_CODE)
            val name = obj.optString("latest_version_name", BuildConfig.VERSION_NAME)
            val dl = obj.optString("download_url", "").trim()
            val notes = obj.optString("notes", "").trim()
            return AppUpdateBanner(
                latestVersionName = name,
                latestVersionCode = code,
                downloadUrl = dl,
                releaseNotes = notes,
                isUpdateAvailable = code > BuildConfig.VERSION_CODE && dl.isNotBlank()
            )
        }
        if (obj.has("tag_name")) {
            val tag = obj.optString("tag_name", "").trim()
            val assets = obj.optJSONArray("assets")
            var apkAssetUrl = ""
            var firstAssetUrl = ""
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val u = a.optString("browser_download_url", "").trim()
                    val n = a.optString("name", "").trim()
                    if (firstAssetUrl.isBlank() && u.isNotBlank()) firstAssetUrl = u
                    if (u.isNotBlank() && (n.endsWith(".apk", ignoreCase = true) || u.endsWith(".apk", ignoreCase = true))) {
                        apkAssetUrl = u
                        break
                    }
                }
            }
            val dl = apkAssetUrl.ifBlank { firstAssetUrl }.ifBlank { obj.optString("html_url", "").trim() }
            val notes = obj.optString("body", "").take(240).trim()
            val codeMatch = Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE).find(notes)
            val embeddedCode = codeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            val newer = isRemoteVersionNewer(tag, embeddedCode)
            return AppUpdateBanner(
                latestVersionName = tag,
                latestVersionCode = embeddedCode ?: if (newer) BuildConfig.VERSION_CODE + 1 else BuildConfig.VERSION_CODE,
                downloadUrl = dl,
                releaseNotes = notes,
                isUpdateAvailable = newer && dl.isNotBlank()
            )
        }
        return null
    }

    private fun parseModelsJson(raw: String): RemoteModelConfig = runCatching {
        val obj = JSONObject(raw)
        RemoteModelConfig(
            geminiModel = obj.optString("gemini", obj.optString("geminiModel", "")).trim(),
            geminiTtsModel = obj.optString("gemini_tts", obj.optString("geminiTtsModel", "")).trim(),
            geminiLiveModel = obj.optString("gemini_live", obj.optString("geminiLiveModel", "")).trim(),
            openAiModel = obj.optString("openai", obj.optString("openAiModel", "")).trim(),
            claudeModel = obj.optString("claude", obj.optString("claudeModel", "")).trim(),
            customModel = obj.optString("custom", obj.optString("customModel", "")).trim()
        )
    }.getOrDefault(RemoteModelConfig())

    private fun parseSkillsJson(raw: String): List<DynamicOtaSkill> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    DynamicOtaSkill(
                        id = obj.optString("id", "skill_$i"),
                        title = obj.optString("title", "Skill"),
                        triggerPhrase = obj.optString("trigger_phrase", ""),
                        category = obj.optString("category", "Live Skill"),
                        promptTemplate = obj.optString("prompt_template", ""),
                        terminalCommand = obj.optString("terminal_command", ""),
                        isRemote = obj.optBoolean("is_remote", false)
                    )
                )
            }
        }
    }.getOrDefault(defaultSeedSkills())

    private fun parseUpdateBannerJson(raw: String): AppUpdateBanner? = runCatching {
        val obj = JSONObject(raw)
        AppUpdateBanner(
            latestVersionName = obj.optString("latest_version_name", ""),
            latestVersionCode = obj.optInt("latest_version_code", BuildConfig.VERSION_CODE),
            downloadUrl = obj.optString("download_url", ""),
            releaseNotes = obj.optString("release_notes", ""),
            isUpdateAvailable = obj.optBoolean("is_update_available", false)
        )
    }.getOrNull()
}
