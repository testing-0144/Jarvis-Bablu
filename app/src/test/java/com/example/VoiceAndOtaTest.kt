package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import com.example.brain.BrainRouter
import com.example.brain.PromptBuilder
import com.example.data.BabluRepository
import com.example.data.local.AssistantPreferences
import com.example.data.local.StoredKeysSnapshot
import com.example.files.SafFileAssistant
import com.example.model.ProviderType
import com.example.model.VoicePersona
import com.example.ota.DynamicOtaSkill
import com.example.ota.LiveOtaConfigManager
import com.example.ota.LiveOtaState
import com.example.voice.TtsManager
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class VoiceAndOtaTest {

    private fun enableNetworkCapabilities(context: Context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        if (network != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Shadows.shadowOf(cm).setNetworkCapabilities(network, caps)
        }
    }

    @Test
    fun `liveOta syncs remote manifest and github release into update popup banner`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val ota = LiveOtaConfigManager(context)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        server.createContext("/bablu-live.json") { exchange ->
            val manifest = JSONObject().apply {
                put("config_version", 7)
                put("prompt_addendum", "Respond with warm Hinglish precision.")
                put(
                    "skills",
                    JSONArray().put(
                        JSONObject().apply {
                            put("id", "live_cricket")
                            put("title", "Live Cricket Trivia")
                            put("trigger_phrase", "cricket quiz")
                            put("prompt_template", "Ask 1 cricket quiz question.")
                            put("terminal_command", "")
                        }
                    )
                )
                put(
                    "app_update",
                    JSONObject().apply {
                        put("latest_version_code", BuildConfig.VERSION_CODE + 1)
                        put("latest_version_name", "2.0.0")
                        put("download_url", "https://example.com/bablu-2.0.0.apk")
                        put("notes", "Realistic voice & zero-APK sync")
                    }
                )
            }.toString()
            val bytes = manifest.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        server.createContext("/github-latest.json") { exchange ->
            val gh = JSONObject().apply {
                put("tag_name", "v9.9.9")
                put("html_url", "https://github.com/owner/bablu/releases/tag/v9.9.9")
                put("body", "Major AI Studio release")
                put(
                    "assets",
                    JSONArray().put(
                        JSONObject().put("browser_download_url", "https://github.com/owner/bablu/releases/download/v9.9.9/bablu.apk")
                    )
                )
            }.toString()
            val bytes = gh.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val res = ota.syncNow(
                manifestUrlOverride = "$base/bablu-live.json",
                releaseUrlOverride = "$base/github-latest.json"
            )
            assertTrue(res.isSuccess)
            val snap = ota.getSnapshot()
            assertEquals(7, snap.configVersion)
            assertEquals("Respond with warm Hinglish precision.", snap.livePromptAddendum)
            assertTrue(snap.dynamicSkills.any { it.id == "live_cricket" && it.isRemote })
            val upd = requireNotNull(snap.availableUpdate)
            assertTrue(upd.isUpdateAvailable)
            assertEquals("v9.9.9", upd.latestVersionName)
            assertTrue(upd.downloadUrl.endsWith("bablu.apk"))

            val matched = ota.matchTriggerSkill("Bablu cricket quiz chalao", snap.dynamicSkills)
            assertEquals("live_cricket", matched?.id)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `promptBuilder injects live ota prompt addendum and active skills`() {
        val otaState = LiveOtaState(
            configVersion = 4,
            livePromptAddendum = "Always greet Boss politely before tool calls.",
            dynamicSkills = listOf(
                DynamicOtaSkill(
                    id = "study_timer",
                    title = "Pomodoro Coach",
                    triggerPhrase = "study start",
                    promptTemplate = "Guide user for a 25 minute deep focus sprint."
                )
            )
        )
        val prompt = PromptBuilder.buildOnlineSystemPrompt(
            prefs = AssistantPreferences(),
            inputType = "voice",
            isOnline = true,
            tokensUsedThisMonth = 100L,
            activeRules = emptyList(),
            liveOtaState = otaState
        )
        assertTrue(prompt.contains("LIVE OTA UPDATES (Config v4)"))
        assertTrue(prompt.contains("Always greet Boss politely before tool calls."))
        assertTrue(prompt.contains("Pomodoro Coach"))
    }

    @Test
    fun `ttsManager streams realistic audio across Gemini OpenAI and ElevenLabs`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        enableNetworkCapabilities(context)
        val repo = BabluRepository(context)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        val pcmSample = ByteArray(128) { 42 }
        val pcmBase64 = Base64.encodeToString(pcmSample, Base64.NO_WRAP)
        var hitGemini = false
        var geminiTtsPath = ""
        var geminiTtsTextPayload = ""
        var returnGemini404 = false
        var hitOpenAi = false
        var hitEleven = false

        server.createContext("/v1beta/models/") { exchange ->
            hitGemini = true
            geminiTtsPath = exchange.requestURI.path
            val reqBody = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            geminiTtsTextPayload = JSONObject(reqBody)
                .optJSONArray("contents")
                ?.optJSONObject(0)
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                .orEmpty()
            if (returnGemini404) {
                val err = JSONObject().put("error", JSONObject().put("code", 404).put("message", "TTS model retired")).toString()
                val bytes = err.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(404, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
                return@createContext
            }
            val body = JSONObject().put(
                "candidates",
                JSONArray().put(
                    JSONObject().put(
                        "content",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject()
                                        .put("mimeType", "audio/L16;rate=24000")
                                        .put("data", pcmBase64)
                                )
                            )
                        )
                    )
                )
            ).toString()
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        server.createContext("/v1/audio/speech") { exchange ->
            hitOpenAi = true
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.sendResponseHeaders(200, pcmSample.size.toLong())
            exchange.responseBody.use { it.write(pcmSample) }
        }

        server.createContext("/v1/text-to-speech/") { exchange ->
            hitEleven = true
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.sendResponseHeaders(200, pcmSample.size.toLong())
            exchange.responseBody.use { it.write(pcmSample) }
        }

        server.start()
        val tts = TtsManager(
            context = context,
            repository = repo,
            geminiBaseUrl = "http://127.0.0.1:${server.address.port}",
            openAiBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
            elevenLabsBaseUrl = "http://127.0.0.1:${server.address.port}/v1"
        )

        try {
            // 1. Gemini key only -> uses Gemini Neural 3.8 Voice automatically with raw text
            assertTrue(
                tts.tryAutoRealisticOrder(
                    text = "Namaste Boss, neural voice ready hai.",
                    persona = VoicePersona.AOEDE,
                    rate = 1.0f,
                    keys = StoredKeysSnapshot(geminiKey = "AIzaTestGemini")
                )
            )
            assertTrue(hitGemini)
            assertTrue(geminiTtsPath.contains("/v1beta/models/gemini-3.8-flash-tts:generateContent"))
            assertEquals("Namaste Boss, neural voice ready hai.", geminiTtsTextPayload)
            assertTrue(tts.activeVoiceBackend.value.contains("Gemini Neural"))
            assertEquals(null, tts.lastVoiceError.value)

            // 1b. Gemini HTTP 404 error surfaces transparently in lastVoiceError
            returnGemini404 = true
            val okAfterErr = tts.tryAutoRealisticOrder(
                text = "Test fallback error visibility",
                persona = VoicePersona.KORE,
                rate = 1.0f,
                keys = StoredKeysSnapshot(geminiKey = "AIzaTestGemini")
            )
            assertEquals(false, okAfterErr)
            assertNotNull(tts.lastVoiceError.value)
            assertTrue(tts.lastVoiceError.value!!.contains("404"))
            returnGemini404 = false

            // 2. OpenAI key -> streams PCM from OpenAI gpt-4o-mini-tts
            assertTrue(
                tts.tryAutoRealisticOrder(
                    text = "Realtime OpenAI voice check.",
                    persona = VoicePersona.FENRIR,
                    rate = 1.0f,
                    keys = StoredKeysSnapshot(openAiKey = "sk-test-openai")
                )
            )
            assertTrue(hitOpenAi)
            assertTrue(tts.activeVoiceBackend.value.contains("OpenAI Realtime PCM"))

            // 3. ElevenLabs key -> prefers ElevenLabs Flash v2.5 lowest latency PCM
            assertTrue(
                tts.tryAutoRealisticOrder(
                    text = "ElevenLabs flash voice streaming.",
                    persona = VoicePersona.PUCK,
                    rate = 1.0f,
                    keys = StoredKeysSnapshot(elevenLabsKey = "xi-test-eleven", geminiKey = "AIzaTestGemini")
                )
            )
            assertTrue(hitEleven)
            assertTrue(tts.activeVoiceBackend.value.contains("ElevenLabs Flash v2.5"))
        } finally {
            tts.shutdown()
            server.stop(0)
            repo.database.close()
        }
    }

    @Test
    fun `liveOta normalizes github web urls and persists encrypted githubToken`() = runBlocking {
        assertEquals(
            "https://raw.githubusercontent.com/testing-0144/Jarvis-Bablu/main/live-config.json",
            LiveOtaConfigManager.normalizeManifestUrl("https://github.com/testing-0144/Jarvis-Bablu/blob/main/live-config.json")
        )
        assertEquals(
            "https://api.github.com/repos/testing-0144/Jarvis-Bablu/releases/latest",
            LiveOtaConfigManager.normalizeReleaseUrl("https://github.com/testing-0144/Jarvis-Bablu/releases/latest")
        )
        val suggested = LiveOtaConfigManager.suggestUrlsForRepo("testing-0144/Jarvis-Bablu")
        assertNotNull(suggested)
        assertEquals(
            "https://raw.githubusercontent.com/testing-0144/Jarvis-Bablu/main/live-config.json",
            suggested!!.first
        )
        assertEquals(
            "https://api.github.com/repos/testing-0144/Jarvis-Bablu/releases/latest",
            suggested.second
        )

        val context = RuntimeEnvironment.getApplication()
        val repo = BabluRepository(context)
        try {
            repo.keyVault.saveAllKeys(
                StoredKeysSnapshot(
                    geminiKey = "AIzaTest1234567890",
                    githubToken = "Bearer ghp_privateRepoToken999"
                )
            )
            val snap = repo.keyVault.getSnapshot()
            assertEquals("ghp_privateRepoToken999", snap.githubToken)
            assertEquals("AIzaTest1234567890", snap.geminiKey)
        } finally {
            repo.database.close()
        }
    }

    @Test
    fun `liveOta remote models override BrainRouter and TtsManager dynamically without APK rebuild`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        enableNetworkCapabilities(context)
        val repo = BabluRepository(context)
        val ota = LiveOtaConfigManager(context, repo.keyVault)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        var capturedChatPath = ""
        var capturedTtsPath = ""
        val pcmSample = ByteArray(64) { 21 }
        val pcmBase64 = Base64.encodeToString(pcmSample, Base64.NO_WRAP)

        server.createContext("/live-config.json") { exchange ->
            val manifest = JSONObject().apply {
                put("config_version", 9)
                put(
                    "models",
                    JSONObject().apply {
                        put("gemini", "gemini-4.0-pro-live")
                        put("gemini_tts", "gemini-4.0-flash-tts")
                        put("gemini_live", "models/gemini-4.0-live")
                        put("claude", "claude-haiku-5-5")
                    }
                )
            }.toString()
            val bytes = manifest.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        server.createContext("/releases-latest.json") { exchange ->
            val gh = JSONObject().apply {
                put("tag_name", "v1.0.5")
                put("html_url", "https://github.com/testing-0144/Jarvis-Bablu/releases/tag/v1.0.5")
                put("body", "Automated CI release\nversionCode: 42")
                put(
                    "assets",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("name", "checksums.txt")
                                .put("browser_download_url", "https://github.com/testing-0144/Jarvis-Bablu/releases/download/v1.0.5/checksums.txt")
                        )
                        .put(
                            JSONObject()
                                .put("name", "Bablu-1.0.5.apk")
                                .put("browser_download_url", "https://github.com/testing-0144/Jarvis-Bablu/releases/download/v1.0.5/Bablu-1.0.5.apk")
                        )
                )
            }.toString()
            val bytes = gh.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        server.createContext("/v1beta/models/") { exchange ->
            val path = exchange.requestURI.path
            val bodyJson = if (path.contains("flash-tts")) {
                capturedTtsPath = path
                JSONObject().put(
                    "candidates",
                    JSONArray().put(
                        JSONObject().put(
                            "content",
                            JSONObject().put(
                                "parts",
                                JSONArray().put(
                                    JSONObject().put(
                                        "inlineData",
                                        JSONObject()
                                            .put("mimeType", "audio/L16;rate=24000")
                                            .put("data", pcmBase64)
                                    )
                                )
                            )
                        )
                    )
                ).toString()
            } else {
                capturedChatPath = path
                val replyPayload = JSONObject().put("reply", "OTA model synced!").toString()
                JSONObject().apply {
                    put(
                        "candidates",
                        JSONArray().put(
                            JSONObject().put(
                                "content",
                                JSONObject().put(
                                    "parts",
                                    JSONArray().put(JSONObject().put("text", replyPayload))
                                )
                            )
                        )
                    )
                    put(
                        "usageMetadata",
                        JSONObject().put("promptTokenCount", 12).put("candidatesTokenCount", 6)
                    )
                }.toString()
            }
            val bytes = bodyJson.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        server.start()
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val brainRouter = BrainRouter(
            context = context,
            repository = repo,
            safFileAssistant = SafFileAssistant(context),
            geminiBaseUrl = baseUrl,
            openAiBaseUrl = "$baseUrl/v1",
            claudeBaseUrl = "$baseUrl/v1/messages",
            liveOtaConfigManager = ota
        )
        val tts = TtsManager(
            context = context,
            repository = repo,
            geminiBaseUrl = baseUrl,
            openAiBaseUrl = "$baseUrl/v1",
            elevenLabsBaseUrl = "$baseUrl/v1",
            liveOtaConfigManager = ota
        )

        try {
            // Semantic version checks without explicit versionCode
            assertTrue(LiveOtaConfigManager.isRemoteVersionNewer("v1.0.5"))
            assertFalse(LiveOtaConfigManager.isRemoteVersionNewer("v1.0.0"))

            val syncRes = ota.syncNow(
                manifestUrlOverride = "$baseUrl/live-config.json",
                releaseUrlOverride = "$baseUrl/releases-latest.json"
            )
            assertTrue(syncRes.isSuccess)
            val snap = ota.getSnapshot()
            assertEquals("gemini-4.0-pro-live", snap.remoteModels.geminiModel)
            assertEquals("gemini-4.0-flash-tts", snap.remoteModels.geminiTtsModel)
            assertEquals("models/gemini-4.0-live", snap.remoteModels.geminiLiveModel)
            assertEquals("claude-haiku-5-5", snap.remoteModels.claudeModel)

            // Verify .apk asset is preferred over checksums.txt and versionCode: 42 is parsed from body
            val releaseUpdate = requireNotNull(snap.availableUpdate)
            assertTrue(releaseUpdate.isUpdateAvailable)
            assertEquals(42, releaseUpdate.latestVersionCode)
            assertEquals("v1.0.5", releaseUpdate.latestVersionName)
            assertTrue(releaseUpdate.downloadUrl.endsWith("Bablu-1.0.5.apk"))

            // Save Gemini key while keeping default local preferences; BrainRouter + TtsManager must use OTA remote models
            repo.keyVault.saveAllKeys(StoredKeysSnapshot(geminiKey = "AIzaOtaDynamicTestKey"))
            repo.nameStore.setProviders(
                active = ProviderType.GEMINI,
                fallback = ProviderType.OPENAI,
                geminiModel = "gemini-3.8-flash",
                openAiModel = ProviderType.OPENAI.defaultModel,
                claudeModel = ProviderType.CLAUDE.defaultModel,
                customModel = ProviderType.CUSTOM.defaultModel
            )

            val turn = brainRouter.processUserTurn(
                userText = "Hello Bablu",
                inputType = "text",
                monthlyTokensUsed = 0L
            )
            assertEquals("OTA model synced!", turn.replyText)
            assertTrue(capturedChatPath.contains("/v1beta/models/gemini-4.0-pro-live:generateContent"))

            val ttsOk = tts.tryAutoRealisticOrder(
                text = "Voice OTA check.",
                persona = VoicePersona.KORE,
                rate = 1.0f,
                keys = StoredKeysSnapshot(geminiKey = "AIzaOtaDynamicTestKey")
            )
            assertTrue(ttsOk)
            assertTrue(capturedTtsPath.contains("/v1beta/models/gemini-4.0-flash-tts:generateContent"))
        } finally {
            tts.shutdown()
            server.stop(0)
            repo.database.close()
        }
    }
}
