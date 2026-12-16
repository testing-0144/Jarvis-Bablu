package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.brain.ApiKeyClassifier
import com.example.brain.BrainRouter
import com.example.data.BabluRepository
import com.example.data.local.ChatMessageEntity
import com.example.data.local.LocationRuleEntity
import com.example.data.local.StoredKeysSnapshot
import com.example.files.SafFileAssistant
import com.example.model.ProviderType
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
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
class TokenBreakdownAndMenuTest {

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
    fun `estimateCostUsd computes exact model-aware pricing across providers`() {
        val geminiFlash = ApiKeyClassifier.estimateCostUsd("Gemini", "gemini-2.5-flash", 1000, 1000)
        val gpt4o = ApiKeyClassifier.estimateCostUsd("OpenAI", "gpt-4o", 1000, 1000)
        val claudeSonnet = ApiKeyClassifier.estimateCostUsd("Claude", "claude-sonnet-4", 1000, 1000)
        val groqCost = ApiKeyClassifier.estimateCostUsd("Groq", "llama-3.3-70b-versatile", 1000, 1000)
        val localCost = ApiKeyClassifier.estimateCostUsd("Custom / Home Server", "ollama-llama3", 1000, 1000)

        assertTrue(geminiFlash > 0.0 && geminiFlash < gpt4o)
        assertTrue(claudeSonnet > gpt4o)
        assertTrue(groqCost > 0.0 && groqCost < gpt4o)
        assertEquals(0.0, localCost, 1e-9)
    }

    @Test
    fun `openai sse stream captures stream_options usage and stores model breakdown`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        enableNetworkCapabilities(context)
        val repo = BabluRepository(context)
        val saf = SafFileAssistant(context)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        var sawStreamOptions = false
        server.createContext("/v1/chat/completions") { exchange ->
            val reqBody = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(reqBody)
            sawStreamOptions = json.optJSONObject("stream_options")?.optBoolean("include_usage", false) == true

            val ssePayload = buildString {
                append("data: ").append(
                    JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "delta",
                                JSONObject().put("content", "{\"reply\":\"Live token ")
                            )
                        )
                    ).toString()
                ).append("\n\n")
                append("data: ").append(
                    JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "delta",
                                JSONObject().put("content", "tracking active!\",\"tool_call\":null}")
                            )
                        )
                    ).toString()
                ).append("\n\n")
                append("data: ").append(
                    JSONObject()
                        .put("choices", JSONArray())
                        .put(
                            "usage",
                            JSONObject()
                                .put("prompt_tokens", 55)
                                .put("completion_tokens", 18)
                        )
                        .toString()
                ).append("\n\n")
                append("data: [DONE]\n\n")
            }.toByteArray(Charsets.UTF_8)

            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, ssePayload.size.toLong())
            exchange.responseBody.use { it.write(ssePayload) }
        }
        server.start()

        try {
            repo.nameStore.setProviders(
                active = ProviderType.OPENAI,
                fallback = ProviderType.GEMINI,
                geminiModel = "gemini-2.5-flash",
                openAiModel = "gpt-4o-mini",
                claudeModel = "claude-3-5-haiku-latest",
                customModel = "local-model"
            )
            repo.keyVault.saveAllKeys(StoredKeysSnapshot(openAiKey = "sk-proj-stream-usage-check"))

            val router = BrainRouter(
                context = context,
                repository = repo,
                safFileAssistant = saf,
                openAiBaseUrl = "http://127.0.0.1:${server.address.port}/v1"
            )

            val streamed = StringBuilder()
            val turn = router.processUserTurn(
                userText = "Check tokens",
                inputType = "text",
                monthlyTokensUsed = 0L,
                onPartialText = { streamed.clear(); streamed.append(it) }
            )

            assertTrue(sawStreamOptions)
            assertFalse(turn.usedOfflineFallback)
            assertEquals("OpenAI", turn.providerUsed)
            assertEquals("gpt-4o-mini", turn.modelUsed)
            assertEquals(55, turn.inputTokens)
            assertEquals(18, turn.outputTokens)
            assertEquals("Live token tracking active!", turn.replyText)

            val modelRows = repo.observeMonthlyModelBreakdown().first()
            assertEquals(1, modelRows.size)
            assertEquals("OpenAI", modelRows[0].provider)
            assertEquals("gpt-4o-mini", modelRows[0].model)
            assertEquals(55L, modelRows[0].inputTokens)
            assertEquals(18L, modelRows[0].outputTokens)
            assertEquals(73L, modelRows[0].totalTokens)
            assertEquals(1, modelRows[0].callCount)
            val expectedCost = ApiKeyClassifier.estimateCostUsd("OpenAI", "gpt-4o-mini", 55, 18)
            assertEquals(expectedCost, modelRows[0].totalUsd, 1e-8)

            val recent = repo.observeRecentTokenUsage(10).first()
            assertEquals(1, recent.size)
            assertEquals(73, recent[0].inputTokens + recent[0].outputTokens)
        } finally {
            server.stop(0)
            repo.database.close()
        }
    }

    @Test
    fun `chat message deletion and rule deletion work for 3-dot menus`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repo = BabluRepository(context)
        try {
            val id1 = repo.insertMessage(
                ChatMessageEntity(
                    role = "assistant",
                    content = "Hello Boss",
                    providerUsed = "Gemini",
                    modelUsed = "gemini-2.5-flash",
                    tokensUsed = 42
                )
            )
            val id2 = repo.insertMessage(
                ChatMessageEntity(
                    role = "user",
                    content = "Delete me"
                )
            )
            repo.deleteMessage(id2)
            val msgs = repo.observeMessages().first()
            assertEquals(1, msgs.size)
            assertEquals(id1, msgs[0].id)
            assertEquals("gemini-2.5-flash", msgs[0].modelUsed)
            assertEquals(42, msgs[0].tokensUsed)

            repo.upsertRule(
                LocationRuleEntity(
                    id = "custom_gym",
                    name = "Gym",
                    modeKey = "silent",
                    latitude = 28.6139,
                    longitude = 77.2090,
                    radiusMeters = 120,
                    timeWindow = "18:00-20:00",
                    dndOn = true,
                    rejectCallsAutoReply = false,
                    silenceNotifications = true,
                    volumePercent = 0,
                    isActive = false
                )
            )
            repo.deleteRule("custom_gym")
            val rules = repo.observeRules().first()
            assertFalse(rules.any { it.id == "custom_gym" })
        } finally {
            repo.database.close()
        }
    }
}
