package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.brain.ApiKeyClassifier
import com.example.brain.BrainRouter
import com.example.data.BabluRepository
import com.example.data.local.StoredKeysSnapshot
import com.example.files.SafFileAssistant
import com.example.model.ProviderType
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class UniversalApiKeyTest {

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
    fun `sanitizeKey cleans Bearer quotes newlines invisible unicode and surrounding text`() {
        assertEquals("AIzaSyTestKey123", ApiKeyClassifier.sanitizeKey("  GEMINI_API_KEY=\"AIzaSyTestKey123\"\n "))
        assertEquals("gsk_test_999", ApiKeyClassifier.sanitizeKey("Authorization: Bearer gsk_test_999"))
        assertEquals("sk-proj-abc", ApiKeyClassifier.sanitizeKey("  Bearer 'sk-proj-abc'  "))
        assertEquals(
            "AIzaSyCleanedInvisible12345",
            ApiKeyClassifier.sanitizeKey("\u200B\uFEFFMy Gemini key is: AIzaSyCleanedInvisible12345\u00A0")
        )
        assertEquals(
            "AIzaSyFromUrl987654321",
            ApiKeyClassifier.sanitizeKey("https://generativelanguage.googleapis.com/v1beta/models?key=AIzaSyFromUrl987654321")
        )
        assertEquals("Together AI", ApiKeyClassifier.detect("tgp_v1_abcdef123456")?.serviceName)
        assertEquals("Fireworks AI", ApiKeyClassifier.detect("fw_abcdef123456")?.serviceName)
        assertEquals("SambaNova", ApiKeyClassifier.detect("12345678-1234-1234-1234-1234567890ab")?.serviceName)
        val aqSpec = ApiKeyClassifier.detect("GEMINI_API_KEY=\"AQ.TestVertexExpressKey123456\"")
        assertEquals("Google Vertex Express (Gemini)", aqSpec?.serviceName)
        assertEquals(ProviderType.GEMINI, aqSpec?.providerType)
        assertEquals("AQ.TestVertexExpressKey123456", ApiKeyClassifier.sanitizeKey("My key: AQ.TestVertexExpressKey123456"))
    }

    @Test
    fun `normalizeForSave routes misplaced keys and populates endpoints automatically`() {
        // Case 1: Groq key pasted into OpenAI box while active was Gemini
        val groqNormalized = ApiKeyClassifier.normalizeForSave(
            active = ProviderType.GEMINI,
            fallback = ProviderType.OPENAI,
            geminiModel = "gemini-3.8-flash",
            openAiModel = "gpt-4o-mini",
            claudeModel = "claude-haiku-5-5",
            customModel = "local-model",
            rawKeys = StoredKeysSnapshot(openAiKey = "Bearer gsk_my_groq_secret")
        )
        assertEquals(ProviderType.CUSTOM, groqNormalized.activeProvider)
        assertEquals("https://api.groq.com/openai/v1", groqNormalized.keys.customBaseUrl)
        assertEquals("gsk_my_groq_secret", groqNormalized.keys.customApiKey)
        assertEquals("llama-3.3-70b-versatile", groqNormalized.customModel)
        assertEquals("Groq", groqNormalized.detectedLabel)

        // Case 2: Gemini AIza key pasted into Custom Key box without URL
        val gemNormalized = ApiKeyClassifier.normalizeForSave(
            active = ProviderType.CUSTOM,
            fallback = ProviderType.OPENAI,
            geminiModel = "gemini-3.8-flash",
            openAiModel = "gpt-4o-mini",
            claudeModel = "claude-haiku-5-5",
            customModel = "local-model",
            rawKeys = StoredKeysSnapshot(customApiKey = "AIzaSyExampleKeyXYZ")
        )
        assertEquals(ProviderType.GEMINI, gemNormalized.activeProvider)
        assertEquals("AIzaSyExampleKeyXYZ", gemNormalized.keys.geminiKey)
        assertEquals("", gemNormalized.keys.customApiKey)
        assertTrue(gemNormalized.keys.hasAnyOnlineLlmKey())

        // Case 3: OpenRouter key in customApiKey without manual base URL counts as valid credentials
        val orSnap = StoredKeysSnapshot(customApiKey = "sk-or-v1-test123")
        assertTrue(orSnap.hasCredentialsFor(ProviderType.CUSTOM))
        assertTrue(orSnap.hasAnyOnlineLlmKey())
    }

    @Test
    fun `brainRouter routes misplaced sk-proj key in custom box to OpenAI endpoint and succeeds`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        enableNetworkCapabilities(context)
        val repo = BabluRepository(context)
        val saf = SafFileAssistant(context)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        var seenAuth = ""
        server.createContext("/v1/chat/completions") { exchange ->
            seenAuth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val body = JSONObject().apply {
                put("choices", JSONArray().put(
                    JSONObject().put("message", JSONObject().put("content", "{\"reply\":\"Haan Boss, OpenAI key kaam kar rahi hai!\",\"tool_call\":null}"))
                ))
                put("usage", JSONObject().put("prompt_tokens", 12).put("completion_tokens", 8))
            }.toString()
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            // User mistakenly selected GEMINI active and pasted OpenAI sk-proj key into customApiKey!
            repo.nameStore.setProviders(
                active = ProviderType.GEMINI,
                fallback = ProviderType.CUSTOM,
                geminiModel = "gemini-3.8-flash",
                openAiModel = "gpt-4o-mini",
                claudeModel = "claude-haiku-5-5",
                customModel = "local-model"
            )
            repo.keyVault.saveAllKeys(StoredKeysSnapshot(customApiKey = "sk-proj-hello-test-key"))

            val base = "http://127.0.0.1:${server.address.port}/v1"
            val router = BrainRouter(context, repo, saf, openAiBaseUrl = base)

            val turn = router.processUserTurn("Hello", "text", 0L)
            assertFalse(turn.usedOfflineFallback)
            assertEquals("OpenAI", turn.providerUsed)
            assertEquals("Haan Boss, OpenAI key kaam kar rahi hai!", turn.replyText)
            assertEquals("Bearer sk-proj-hello-test-key", seenAuth)
        } finally {
            server.stop(0)
            repo.database.close()
        }
    }

    @Test
    fun `gemini 404 model error falls back cleanly to gemini-3_8-flash and migrates legacy saved models`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        enableNetworkCapabilities(context)
        val repo = BabluRepository(context)
        val saf = SafFileAssistant(context)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        val hitModels = mutableListOf<String>()
        server.createContext("/v1beta/models/") { exchange ->
            val path = exchange.requestURI.path
            hitModels.add(path)
            if (path.contains("gemini-99-unknown")) {
                val err = JSONObject().put("error", JSONObject().put("code", 404).put("message", "models/gemini-99-unknown is not found")).toString()
                val bytes = err.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(404, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
                return@createContext
            }
            val ok = JSONObject().apply {
                put("candidates", JSONArray().put(
                    JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "LIVE OK"))))
                ))
                put("usageMetadata", JSONObject().put("promptTokenCount", 10).put("candidatesTokenCount", 2))
            }.toString()
            val bytes = ok.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            // Verify retired models passed into setProviders are automatically migrated!
            repo.nameStore.setProviders(
                active = ProviderType.GEMINI,
                fallback = ProviderType.OPENAI,
                geminiModel = "gemini-2.5-flash",
                openAiModel = "gpt-4o-mini",
                claudeModel = "claude-3-5-haiku-latest",
                customModel = "local-model"
            )
            val migratedSnap = repo.nameStore.getSnapshot()
            assertEquals("gemini-3.8-flash", migratedSnap.geminiModel)
            assertEquals("claude-haiku-5-5", migratedSnap.claudeModel)

            repo.nameStore.setProviders(
                active = ProviderType.GEMINI,
                fallback = ProviderType.OPENAI,
                geminiModel = "gemini-99-unknown",
                openAiModel = "gpt-4o-mini",
                claudeModel = "claude-haiku-5-5",
                customModel = "local-model"
            )
            repo.keyVault.saveAllKeys(StoredKeysSnapshot(geminiKey = "AIzaSyFallbackCheck99"))

            val router = BrainRouter(context, repo, saf, geminiBaseUrl = "http://127.0.0.1:${server.address.port}")
            val probe = router.runLiveApiProbe()
            assertTrue(probe.isSuccess)
            val telemetry = probe.getOrThrow()
            assertEquals("Gemini", telemetry.providerLabel)
            assertEquals("gemini-3.8-flash", telemetry.modelName)
            assertTrue(hitModels.any { it.contains("gemini-99-unknown") })
            assertTrue(hitModels.any { it.contains("gemini-3.8-flash") })
            assertFalse(hitModels.any { it.contains("gemini-2.0-flash") })
        } finally {
            server.stop(0)
            repo.database.close()
        }
    }

    @Test
    fun `vertex express AQ key routes to publishers google endpoint with x-goog-api-key header`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        enableNetworkCapabilities(context)
        val repo = BabluRepository(context)
        val saf = SafFileAssistant(context)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        var capturedPath = ""
        var capturedHeader = ""
        server.createContext("/v1/publishers/google/models/") { exchange ->
            capturedPath = exchange.requestURI.path
            capturedHeader = exchange.requestHeaders.getFirst("x-goog-api-key").orEmpty()
            val ok = JSONObject().apply {
                put("candidates", JSONArray().put(
                    JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "LIVE OK"))))
                ))
                put("usageMetadata", JSONObject().put("promptTokenCount", 9).put("candidatesTokenCount", 3))
            }.toString()
            val bytes = ok.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            assertEquals("", com.example.data.local.ApiKeyVault.buildInjectedGeminiKey())
            repo.keyVault.saveAllKeys(StoredKeysSnapshot(geminiKey = "AQ.UnitTestVertexKey123456"))
            val base = "http://127.0.0.1:${server.address.port}"
            val router = BrainRouter(context, repo, saf, vertexExpressBaseUrl = base)
            val probe = router.runLiveApiProbe()
            assertTrue(probe.isSuccess)
            val telemetry = probe.getOrThrow()
            assertEquals("Vertex Express Gemini", telemetry.providerLabel)
            assertTrue(capturedPath.contains("/v1/publishers/google/models/"))
            assertEquals("AQ.UnitTestVertexKey123456", capturedHeader)
        } finally {
            server.stop(0)
            repo.database.close()
        }
    }
}
