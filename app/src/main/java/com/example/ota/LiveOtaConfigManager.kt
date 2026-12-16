package com.example.ota

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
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

data class LiveOtaState(
    val manifestUrl: String = "",
    val releaseCheckUrl: String = "",
    val autoSyncOnLaunch: Boolean = true,
    val configVersion: Int = 1,
    val lastSyncedAtMs: Long = 0L,
    val lastSyncStatus: String = "Built-in live skills active (no remote URL set yet)",
    val livePromptAddendum: String = "",
    val dynamicSkills: List<DynamicOtaSkill> = defaultSeedSkills(),
    val availableUpdate: AppUpdateBanner? = null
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

class LiveOtaConfigManager(private val context: Context) {

    companion object {
        private val KEY_MANIFEST_URL = stringPreferencesKey("ota_manifest_url")
        private val KEY_RELEASE_URL = stringPreferencesKey("ota_release_url")
        private val KEY_AUTO_SYNC = booleanPreferencesKey("ota_auto_sync")
        private val KEY_CONFIG_VERSION = intPreferencesKey("ota_config_version")
        private val KEY_LAST_SYNC_MS = longPreferencesKey("ota_last_sync_ms")
        private val KEY_LAST_STATUS = stringPreferencesKey("ota_last_status")
        private val KEY_PROMPT_ADDENDUM = stringPreferencesKey("ota_prompt_addendum")
        private val KEY_SKILLS_JSON = stringPreferencesKey("ota_skills_json")
        private val KEY_UPDATE_JSON = stringPreferencesKey("ota_update_json")

        fun sampleManifestTemplate(): String = """
            {
              "config_version": 2,
              "prompt_addendum": "Always address the owner respectfully and keep voice replies crisp.",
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
                "download_url": "https://github.com/your-user/bablu/releases/latest",
                "notes": "New UI & native capabilities"
              }
            }
        """.trimIndent()
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    val stateFlow: Flow<LiveOtaState> = context.liveOtaStore.data.map { p ->
        val rawSkills = p[KEY_SKILLS_JSON]
        val skills = if (rawSkills.isNullOrBlank()) {
            defaultSeedSkills()
        } else {
            parseSkillsJson(rawSkills)
        }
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
            availableUpdate = updateBanner
        )
    }

    suspend fun getSnapshot(): LiveOtaState = stateFlow.first()

    suspend fun saveUrlsAndAutoSync(
        manifestUrl: String,
        releaseCheckUrl: String,
        autoSyncOnLaunch: Boolean
    ) {
        context.liveOtaStore.edit { p ->
            p[KEY_MANIFEST_URL] = manifestUrl.trim()
            p[KEY_RELEASE_URL] = releaseCheckUrl.trim()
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

    suspend fun syncNow(
        manifestUrlOverride: String? = null,
        releaseUrlOverride: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cur = getSnapshot()
        val mUrl = (manifestUrlOverride ?: cur.manifestUrl).trim()
        val rUrl = (releaseUrlOverride ?: cur.releaseCheckUrl).trim()
        if (mUrl.isBlank() && rUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Manifest JSON URL ya GitHub Releases URL daalein."))
        }

        val summaries = mutableListOf<String>()
        var nextVersion = cur.configVersion
        var nextAddendum = cur.livePromptAddendum
        var nextSkills = cur.dynamicSkills
        var nextUpdate = cur.availableUpdate

        if (mUrl.isNotBlank()) {
            val res = fetchJson(mUrl)
            if (res.isFailure) {
                val msg = res.exceptionOrNull()?.message ?: "Manifest fetch failed"
                recordSyncStatus("Sync failed: $msg")
                return@withContext Result.failure(IllegalStateException(msg))
            }
            val json = res.getOrThrow()
            nextVersion = json.optInt("config_version", cur.configVersion)
            if (json.has("prompt_addendum")) {
                nextAddendum = json.optString("prompt_addendum", "").trim()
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
            summaries.add("Config v$nextVersion synced (${nextSkills.size} live skills)")
        }

        if (rUrl.isNotBlank()) {
            val rRes = fetchJson(rUrl)
            if (rRes.isSuccess) {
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
                }
            }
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
        Result.success(finalMsg)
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

    private fun fetchJson(url: String): Result<JSONObject> = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Bablu-Android-OTA")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val raw = resp.body?.string().orEmpty()
            JSONObject(raw)
        }
    }

    private fun parseReleaseJson(obj: JSONObject): AppUpdateBanner? {
        // Supports both custom {latest_version_code, latest_version_name, download_url, notes}
        // AND GitHub Releases API {tag_name, html_url, body, assets:[{browser_download_url}]}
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
            val normTag = tag.removePrefix("v").trim()
            val assetUrl = obj.optJSONArray("assets")
                ?.optJSONObject(0)
                ?.optString("browser_download_url", "")
                .orEmpty()
            val dl = assetUrl.ifBlank { obj.optString("html_url", "").trim() }
            val notes = obj.optString("body", "").take(240).trim()
            val newer = normTag.isNotBlank() && normTag != BuildConfig.VERSION_NAME
            return AppUpdateBanner(
                latestVersionName = tag,
                latestVersionCode = if (newer) BuildConfig.VERSION_CODE + 1 else BuildConfig.VERSION_CODE,
                downloadUrl = dl,
                releaseNotes = notes,
                isUpdateAvailable = newer && dl.isNotBlank()
            )
        }
        return null
    }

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
