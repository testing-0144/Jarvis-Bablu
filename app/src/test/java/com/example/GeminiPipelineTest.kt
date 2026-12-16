package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import com.example.brain.BrainRouter
import com.example.data.BabluRepository
import com.example.data.local.StoredKeysSnapshot
import com.example.files.SafFileAssistant
import com.example.model.ProviderType
import com.example.model.ToolName
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiPipelineTest {

    private lateinit var server: HttpServer
    private lateinit var context: Context
    private lateinit var repository: BabluRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        repository = BabluRepository(context)

        // Ensure Robolectric reports an active internet-capable network
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        if (network != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Shadows.shadowOf(cm).setNetworkCapabilities(network, caps)
        }

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
    }

    @After
    fun teardown() {
        server.stop(0)
        repository.database.close()
    }

    @Test
    fun `gemini pipeline sends valid request, parses structured tool call, and records tokens`() = runBlocking {
        var capturedPath = ""
        var capturedQuery = ""
        var capturedBody = ""

        server.createContext("/v1beta/models/") { exchange ->
            capturedPath = exchange.requestURI.path
            capturedQuery = exchange.requestURI.query.orEmpty()
            capturedBody = exchange.requestBody.bufferedReader().readText()

            val structuredPayload = JSONObject().apply {
                put("reply", "Ammi ko call laga raha hoon.")
                put("tool_call", JSONObject().apply {
                    put("tool", "call_contact")
                    put("args", JSONObject().put("target", "Ammi"))
                    put("confirm_text", "Ammi ko call karun?")
                })
            }.toString()

            val responseJson = JSONObject().apply {
                put("candidates", JSONArray().put(
                    JSONObject().put("content", JSONObject().put("parts", JSONArray().put(
                        JSONObject().put("text", structuredPayload)
                    )))
                ))
                put("usageMetadata", JSONObject().apply {
                    put("promptTokenCount", 120)
                    put("candidatesTokenCount", 35)
                })
            }.toString()

            val bytes = responseJson.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        // Even if active provider was accidentally set to CUSTOM without URL, BrainRouter falls back to Gemini!
        repository.nameStore.setProviders(
            active = ProviderType.CUSTOM,
            fallback = ProviderType.GEMINI,
            geminiModel = "gemini-2.5-flash",
            openAiModel = ProviderType.OPENAI.defaultModel,
            claudeModel = ProviderType.CLAUDE.defaultModel,
            customModel = ProviderType.CUSTOM.defaultModel
        )
        // Store a test token directly into DataStore via ApiKeyVault or verify BrainRouter handles keys
        repository.keyVault.saveAllKeys(StoredKeysSnapshot(geminiKey = "test-gemini-key-123"))

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val router = BrainRouter(context, repository, SafFileAssistant(context), geminiBaseUrl = baseUrl)

        val result = router.processUserTurn(
            userText = "Ammi ko call kar do",
            inputType = "voice",
            monthlyTokensUsed = 0L
        )

        assertFalse(result.usedOfflineFallback)
        assertEquals("Gemini", result.providerUsed)
        assertEquals("Ammi ko call laga raha hoon.", result.replyText)
        assertNotNull(result.toolCall)
        assertEquals(ToolName.CALL_CONTACT, result.toolCall?.tool)
        assertEquals("Ammi", result.toolCall?.args?.get("target"))
        assertEquals(120, result.inputTokens)
        assertEquals(35, result.outputTokens)

        assertTrue(capturedPath.contains("/v1beta/models/gemini-2.5-flash:generateContent"))
        assertTrue(capturedQuery.contains("key="))
        val reqJson = JSONObject(capturedBody)
        assertEquals(2048, reqJson.getJSONObject("generationConfig").getInt("maxOutputTokens"))
        assertTrue(reqJson.getJSONObject("systemInstruction").toString().contains("Bablu"))

        val monthlyTokens = repository.observeMonthlyTokens().first()
        assertEquals(155L, monthlyTokens)
    }

    @Test
    fun `gemini http error surfaces real error message instead of generic offline text`() = runBlocking {
        server.createContext("/v1beta/models/") { exchange ->
            val errJson = JSONObject().put(
                "error",
                JSONObject()
                    .put("code", 400)
                    .put("message", "API key not valid. Please pass a valid API key.")
            ).toString()
            val bytes = errJson.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(400, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        repository.nameStore.setProviders(
            active = ProviderType.GEMINI,
            fallback = ProviderType.OPENAI,
            geminiModel = "gemini-2.5-flash",
            openAiModel = ProviderType.OPENAI.defaultModel,
            claudeModel = ProviderType.CLAUDE.defaultModel,
            customModel = ProviderType.CUSTOM.defaultModel
        )
        repository.keyVault.saveAllKeys(StoredKeysSnapshot(geminiKey = "bad-key"))

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val router = BrainRouter(context, repository, SafFileAssistant(context), geminiBaseUrl = baseUrl)

        val result = router.processUserTurn(
            userText = "Aaj ka weather kaisa rahega?",
            inputType = "text",
            monthlyTokensUsed = 0L
        )

        assertEquals("API Error", result.providerUsed)
        assertTrue(result.replyText.contains("HTTP 400"))
        assertTrue(result.replyText.contains("API key not valid"))
    }

    @Test
    fun `gemini SSE streaming delivers live partial chunks in real time`() = runBlocking {
        server.createContext("/v1beta/models/") { exchange ->
            val chunk1 = JSONObject().put(
                "candidates",
                JSONArray().put(
                    JSONObject().put(
                        "content",
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Namaste ")))
                    )
                )
            ).toString()
            val chunk2 = JSONObject().apply {
                put(
                    "candidates",
                    JSONArray().put(
                        JSONObject().put(
                            "content",
                            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Boss! Live hoon.")))
                        )
                    )
                )
                put("usageMetadata", JSONObject().put("promptTokenCount", 25).put("candidatesTokenCount", 9))
            }.toString()

            val ssePayload = "data: $chunk1\n\ndata: $chunk2\n\n"
            val bytes = ssePayload.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        repository.nameStore.setProviders(
            active = ProviderType.GEMINI,
            fallback = ProviderType.OPENAI,
            geminiModel = "gemini-2.5-flash",
            openAiModel = ProviderType.OPENAI.defaultModel,
            claudeModel = ProviderType.CLAUDE.defaultModel,
            customModel = ProviderType.CUSTOM.defaultModel
        )
        repository.keyVault.saveAllKeys(StoredKeysSnapshot(geminiKey = "stream-key-123"))

        val partials = mutableListOf<String>()
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val router = BrainRouter(context, repository, SafFileAssistant(context), geminiBaseUrl = baseUrl)

        val result = router.processUserTurn(
            userText = "Hello Bablu",
            inputType = "text",
            monthlyTokensUsed = 0L,
            onPartialText = { partial -> partials.add(partial) }
        )

        assertFalse(result.usedOfflineFallback)
        assertEquals("Gemini", result.providerUsed)
        assertEquals("Namaste Boss! Live hoon.", result.replyText)
        assertEquals(listOf("Namaste ", "Namaste Boss! Live hoon."), partials)
        assertEquals(34L, repository.observeMonthlyTokens().first())
    }
}
