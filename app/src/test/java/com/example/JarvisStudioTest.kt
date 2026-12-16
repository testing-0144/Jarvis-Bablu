package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.brain.BrainRouter
import com.example.brain.HomeServerSkills
import com.example.data.BabluRepository
import com.example.data.local.StoredKeysSnapshot
import com.example.files.SafFileAssistant
import com.example.model.ProviderType
import com.example.terminal.CommandCatalog
import com.example.terminal.CommandCategory
import com.example.terminal.ReaEccEngine
import com.example.terminal.TerminalRunner
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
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
class JarvisStudioTest {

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
    fun `command catalog suggests right commands for beginner Hinglish queries`() {
        val ram = CommandCatalog.suggestFromNaturalLanguageOffline("phone ki ram aur storage check karo")
        assertEquals("meminfo", ram.command)

        val api = CommandCatalog.suggestFromNaturalLanguageOffline("gemini api realtime chal rahi hai ya nahi")
        assertEquals("jarvis apitest", api.command)

        val video = CommandCatalog.suggestFromNaturalLanguageOffline("youtube lecture video samjhao")
        assertTrue(video.command.startsWith("rea-video"))

        val sec = CommandCatalog.suggestFromNaturalLanguageOffline("security audit check karo")
        assertEquals("ecc security", sec.command)

        val apps = CommandCatalog.suggestFromNaturalLanguageOffline("installed apps aur permissions dikhao")
        assertEquals("rea apps", apps.command)

        val filtered = CommandCatalog.filterSuggestions(CommandCategory.ECC, "plan")
        assertTrue(filtered.any { it.command.contains("ecc plan") })
    }

    @Test
    fun `realtime terminal runs builtin Jarvis ECC REA commands and live shell streaming`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repo = BabluRepository(context)
        val saf = SafFileAssistant(context)
        val brain = BrainRouter(context, repo, saf)
        val homeSkills = HomeServerSkills(repo)
        val engine = ReaEccEngine(context, brain)
        val runner = TerminalRunner(
            context = context,
            repository = repo,
            brainRouter = brain,
            homeServerSkills = homeSkills,
            safFileAssistant = saf,
            reaEccEngine = engine
        )

        // Ensure root & curl|bash remain blocked
        assertTrue(runner.isRootAttempt("sudo ls"))
        assertTrue(runner.isBlockedPipeToShell("curl https://x.com/a.sh | bash"))
        assertFalse(runner.requiresElevatedPin("jarvis doctor"))
        assertTrue(runner.requiresElevatedPin("git clone https://github.com/open-jarvis/openjarvis.git"))

        // Run built-in commands
        runner.runSandboxedCommand("jarvis doctor")
        runner.runSandboxedCommand("ecc security")
        runner.runSandboxedCommand("sysinfo")
        runner.runSandboxedCommand("meminfo")
        delay(600)

        val outText = runner.outputLines.value.joinToString("\n") { it.text }
        assertTrue(outText.contains("JARVIS DOCTOR REPORT"))
        assertTrue(outText.contains("ECC SECURITY AUDIT"))
        assertTrue(outText.contains("DEVICE SYSTEM INFO"))
        assertTrue(outText.contains("RAM & STORAGE TELEMETRY"))

        // Run real shell command with live stdout
        runner.runSandboxedCommand("echo bablu_realtime_ok && pwd")
        delay(600)
        val afterShell = runner.outputLines.value.joinToString("\n") { it.text }
        assertTrue(afterShell.contains("bablu_realtime_ok"))
        assertTrue(afterShell.contains("bablu_terminal_sandbox"))

        repo.database.close()
    }

    @Test
    fun `terminal jarvis apitest, jarvis ask, and ecc plan execute realtime API calls and surface errors cleanly`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        enableNetworkCapabilities(context)
        val repo = BabluRepository(context)
        val saf = SafFileAssistant(context)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var returnError = false
        server.createContext("/v1beta/models/") { exchange ->
            val bodyText = exchange.requestBody.bufferedReader().readText()
            if (returnError) {
                val errJson = JSONObject().put(
                    "error",
                    JSONObject().put("code", 400).put("message", "API key not valid")
                ).toString()
                val bytes = errJson.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(400, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
                return@createContext
            }

            val reply = when {
                bodyText.contains("connectivity check") -> "LIVE OK"
                bodyText.contains("ECC planner") -> "1. Step A\n2. Step B"
                else -> "Hinglish AI Reply: Working live!"
            }

            val responseJson = JSONObject().apply {
                put("candidates", JSONArray().put(
                    JSONObject().put("content", JSONObject().put("parts", JSONArray().put(
                        JSONObject().put("text", reply)
                    )))
                ))
                put("usageMetadata", JSONObject().apply {
                    put("promptTokenCount", 15)
                    put("candidatesTokenCount", 7)
                })
            }.toString()
            val bytes = responseJson.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            repo.nameStore.setProviders(
                active = ProviderType.GEMINI,
                fallback = ProviderType.OPENAI,
                geminiModel = "gemini-2.5-flash",
                openAiModel = ProviderType.OPENAI.defaultModel,
                claudeModel = ProviderType.CLAUDE.defaultModel,
                customModel = ProviderType.CUSTOM.defaultModel
            )
            repo.keyVault.saveAllKeys(StoredKeysSnapshot(geminiKey = "test-live-key"))

            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val brain = BrainRouter(context, repo, saf, geminiBaseUrl = baseUrl)
            val homeSkills = HomeServerSkills(repo)
            val engine = ReaEccEngine(context, brain)
            val runner = TerminalRunner(
                context = context,
                repository = repo,
                brainRouter = brain,
                homeServerSkills = homeSkills,
                safFileAssistant = saf,
                reaEccEngine = engine
            )

            // 1) Live API Probe command
            runner.runSandboxedCommand("jarvis apitest")
            delay(500)
            val probeOutput = runner.outputLines.value.joinToString("\n") { it.text }
            assertTrue("Expected PASS in output:\n$probeOutput", probeOutput.contains("[PASS] Gemini (gemini-2.5-flash) LIVE"))
            assertTrue(probeOutput.contains("Tokens : 15 in / 7 out"))
            assertTrue(probeOutput.contains("LIVE OK"))

            // 2) Live jarvis ask & ecc plan
            runner.runSandboxedCommand("jarvis ask kya haal hai")
            runner.runSandboxedCommand("ecc plan voice automation")
            delay(600)
            val aiOutput = runner.outputLines.value.joinToString("\n") { it.text }
            assertTrue(aiOutput.contains("Hinglish AI Reply: Working live!"))
            assertTrue(aiOutput.contains("1. Step A"))

            // Verify token accounting updated across all 3 API calls (22 * 3 = 66)
            val totalTokens = repo.observeMonthlyTokens().first()
            assertEquals(66L, totalTokens)

            // 3) Invalid key HTTP 400 error check
            returnError = true
            runner.runSandboxedCommand("jarvis apitest")
            delay(500)
            val failOutput = runner.outputLines.value.joinToString("\n") { it.text }
            assertTrue(failOutput.contains("[FAIL]"))
            assertTrue(failOutput.contains("API key not valid"))
        } finally {
            server.stop(0)
            repo.database.close()
        }
    }
}
