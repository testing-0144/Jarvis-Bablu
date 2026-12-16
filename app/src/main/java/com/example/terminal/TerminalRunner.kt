package com.example.terminal

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.example.brain.BrainRouter
import com.example.brain.HomeServerSkills
import com.example.brain.OfflineCommandParser
import com.example.data.BabluRepository
import com.example.files.SafFileAssistant
import com.example.ota.LiveOtaConfigManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.util.concurrent.TimeUnit

enum class TerminalLineKind {
    COMMAND,
    OUTPUT,
    ERROR,
    INFO,
    SUCCESS,
    HEADER
}

data class TerminalLine(
    val id: Long = System.nanoTime(),
    val text: String,
    val isError: Boolean = false,
    val isCommand: Boolean = false,
    val kind: TerminalLineKind = when {
        isError -> TerminalLineKind.ERROR
        isCommand -> TerminalLineKind.COMMAND
        else -> TerminalLineKind.OUTPUT
    }
)

data class RepoInstallPlan(
    val repoUrl: String,
    val repoName: String,
    val detectedStack: String,
    val suggestedCommands: List<String>,
    val hardwareNote: String
)

class TerminalRunner(
    private val context: Context,
    private val repository: BabluRepository,
    private val brainRouter: BrainRouter? = null,
    private val homeServerSkills: HomeServerSkills? = null,
    private val safFileAssistant: SafFileAssistant? = null,
    private val reaEccEngine: ReaEccEngine? = null,
    private val liveOtaConfigManager: LiveOtaConfigManager? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val sandboxDir: File = File(context.filesDir, "bablu_terminal_sandbox").apply { mkdirs() }
    private var workingDir: File = sandboxDir
    private var activeProcess: Process? = null
    private var activeWriter: BufferedWriter? = null
    private var activeJob: Job? = null

    private val _currentDir = MutableStateFlow(workingDir.absolutePath)
    val currentDir: StateFlow<String> = _currentDir.asStateFlow()

    private val _outputLines = MutableStateFlow<List<TerminalLine>>(
        listOf(
            TerminalLine(
                text = "Bablu Realtime Terminal v2 (Jarvis • REA • REA-Video • ECC)",
                kind = TerminalLineKind.HEADER
            ),
            TerminalLine(
                text = "Commands yaad rakhne ki zaroorat nahi — neeche suggestion pills tap karein ya 'help' likhein.",
                kind = TerminalLineKind.INFO
            )
        )
    )
    val outputLines: StateFlow<List<TerminalLine>> = _outputLines.asStateFlow()

    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    fun isTermuxInstalled(): Boolean = runCatching {
        context.packageManager.getPackageInfo("com.termux", PackageManager.PackageInfoFlags.of(0))
        true
    }.getOrElse {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo("com.termux", 0)
            true
        }.getOrDefault(false)
    }

    fun requiresElevatedPin(command: String): Boolean {
        val lower = command.lowercase()
        val dangerous = listOf(
            "install", "pip ", "npm ", "git clone", "rm ", "rmdir", "unlink",
            "curl", "wget", "apt ", "pkg ", "chmod", "mv ", "cp "
        )
        return dangerous.any { lower.contains(it) }
    }

    fun isBlockedPipeToShell(command: String): Boolean {
        val lower = command.lowercase()
        return (lower.contains("curl") || lower.contains("wget")) &&
            (lower.contains("| bash") || lower.contains("| sh") || lower.contains("|bash") || lower.contains("|sh"))
    }

    fun isRootAttempt(command: String): Boolean {
        val lower = command.trim().lowercase()
        return lower.startsWith("su ") || lower == "su" || lower.startsWith("sudo ")
    }

    fun sendInput(input: String) {
        val writer = activeWriter ?: return
        scope.launch {
            runCatching {
                writer.write(input)
                writer.newLine()
                writer.flush()
                appendLine("> $input", kind = TerminalLineKind.INFO)
            }.onFailure {
                appendLine("Stdin send failed: ${it.message}", isError = true)
            }
        }
    }

    fun runSandboxedCommand(command: String, useTermuxBridge: Boolean = false) {
        val cmd = command.trim()
        if (cmd.isBlank()) return

        scope.launch {
            val prefs = repository.nameStore.getSnapshot()
            if (prefs.killSwitchActive) {
                appendLine("Kill Switch ON hai — terminal execution blocked.", isError = true)
                return@launch
            }
            if (isRootAttempt(cmd)) {
                appendLine("Blocked: Root (su/sudo) commands allowed nahi hain.", isError = true)
                repository.recordAudit("run_terminal", cmd, "Blocked root attempt", "denied", prefs.speakerRole.key, prefs.speakerName)
                return@launch
            }
            if (isBlockedPipeToShell(cmd)) {
                appendLine("Blocked: 'curl | bash' / 'wget | sh' allowed nahi hai jab tak script inspect na ho.", isError = true)
                repository.recordAudit("run_terminal", cmd, "Blocked pipe-to-shell script", "denied", prefs.speakerRole.key, prefs.speakerName)
                return@launch
            }

            _history.value = (listOf(cmd) + _history.value).distinct().take(25)

            if (cmd.equals("clear", ignoreCase = true) || cmd.equals("cls", ignoreCase = true)) {
                clearOutput()
                return@launch
            }

            appendLine("$ $cmd", isCommand = true)

            if (handleBuiltInCommand(cmd)) {
                repository.recordAudit("run_terminal", cmd, "Executed built-in command", "success", prefs.speakerRole.key, prefs.speakerName)
                return@launch
            }

            if (useTermuxBridge) {
                launchTermuxCommand(cmd)
                repository.recordAudit("run_terminal", cmd, "Dispatched to Termux RUN_COMMAND", "success", prefs.speakerRole.key, prefs.speakerName)
                return@launch
            }

            stopActiveProcess()
            _isRunning.value = true
            activeJob = scope.launch {
                val exitCode = executeInSandbox(cmd)
                _isRunning.value = false
                repository.recordAudit(
                    action = "run_terminal",
                    target = cmd,
                    details = "Sandboxed exit code: $exitCode",
                    status = if (exitCode == 0) "success" else "failed",
                    speakerRole = prefs.speakerRole.key,
                    speakerName = prefs.speakerName
                )
            }
        }
    }

    private suspend fun handleBuiltInCommand(cmd: String): Boolean {
        val trimmed = cmd.trim()
        val lower = trimmed.lowercase()

        when {
            lower == "help" || lower == "?" -> {
                appendLine("=== BABLU BUILT-IN COMMANDS ===", kind = TerminalLineKind.HEADER)
                CommandCatalog.allCommands.forEach { item ->
                    appendLine("  ${item.command.padEnd(20)} -> ${item.description}", kind = TerminalLineKind.OUTPUT)
                }
                return true
            }

            lower == "pwd" -> {
                appendLine(workingDir.absolutePath, kind = TerminalLineKind.SUCCESS)
                return true
            }

            lower == "cd" || lower.startsWith("cd ") -> {
                val arg = trimmed.removePrefix("cd").trim()
                val target = when {
                    arg.isBlank() || arg == "~" -> sandboxDir
                    arg == ".." -> workingDir.parentFile ?: sandboxDir
                    arg.startsWith("/") -> File(arg)
                    else -> File(workingDir, arg)
                }.canonicalFile
                if (!target.exists() || !target.isDirectory) {
                    appendLine("cd: directory nahi mili: ${target.absolutePath}", isError = true)
                } else if (!target.canRead()) {
                    appendLine("cd: Android sandbox permission nahi hai: ${target.absolutePath}", isError = true)
                } else {
                    workingDir = target
                    _currentDir.value = workingDir.absolutePath
                    appendLine("Directory changed -> ${workingDir.absolutePath}", kind = TerminalLineKind.SUCCESS)
                }
                return true
            }

            lower == "sysinfo" -> {
                appendLine("=== DEVICE SYSTEM INFO ===", kind = TerminalLineKind.HEADER)
                appendLine("Model       : ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
                appendLine("Android OS  : Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("CPU ABIs    : ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                appendLine("Sandbox Dir : ${sandboxDir.absolutePath}")
                return true
            }

            lower == "meminfo" -> {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val memInfo = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(memInfo)
                val totalMb = memInfo.totalMem / (1024L * 1024L)
                val availMb = memInfo.availMem / (1024L * 1024L)
                val stat = StatFs(context.filesDir.absolutePath)
                val freeDiskGb = (stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
                val totalDiskGb = (stat.totalBytes / (1024.0 * 1024.0 * 1024.0))
                appendLine("=== RAM & STORAGE TELEMETRY ===", kind = TerminalLineKind.HEADER)
                appendLine("RAM Free    : $availMb MB / $totalMb MB (${if (memInfo.lowMemory) "LOW" else "OK"})", kind = TerminalLineKind.SUCCESS)
                appendLine("Disk Free   : ${String.format("%.2f", freeDiskGb)} GB / ${String.format("%.2f", totalDiskGb)} GB")
                return true
            }

            lower == "battery" -> {
                val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val temp = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                appendLine("=== BATTERY TELEMETRY ===", kind = TerminalLineKind.HEADER)
                appendLine("Level       : ${if (pct >= 0) "$pct%" else "Unknown"} (${if (charging) "Charging" else "Discharging"})", kind = TerminalLineKind.SUCCESS)
                appendLine("Temperature : ${String.format("%.1f", temp)}°C")
                return true
            }

            lower == "netcheck" -> {
                _isRunning.value = true
                val online = brainRouter?.isNetworkOnline() ?: false
                appendLine("Network State: ${if (online) "CONNECTED" else "OFFLINE"}", kind = if (online) TerminalLineKind.SUCCESS else TerminalLineKind.ERROR)
                if (online) {
                    val start = System.currentTimeMillis()
                    val resolved = runCatching { InetAddress.getByName("generativelanguage.googleapis.com").hostAddress }.getOrNull()
                    val ms = System.currentTimeMillis() - start
                    if (resolved != null) {
                        appendLine("Gemini DNS   : $resolved (${ms}ms)", kind = TerminalLineKind.SUCCESS)
                    } else {
                        appendLine("Gemini DNS   : Resolution failed", isError = true)
                    }
                }
                _isRunning.value = false
                return true
            }

            lower == "files" -> {
                val prefs = repository.nameStore.getSnapshot()
                if (prefs.safFolderUri.isBlank() || safFileAssistant == null) {
                    appendLine("Koi SAF folder linked nahi hai. Settings > Permissions ya Chat mein folder link karein.", isError = true)
                    return true
                }
                val items = safFileAssistant.searchFolder(Uri.parse(prefs.safFolderUri), "", maxResults = 25)
                appendLine("=== SAF INDEXED FILES (${items.size}) ===", kind = TerminalLineKind.HEADER)
                items.forEach { item ->
                    val kb = (item.sizeBytes / 1024L).coerceAtLeast(1L)
                    appendLine("  ${item.name} (${kb} KB)")
                }
                return true
            }

            lower == "jarvis apitest" || lower == "apitest" -> {
                _isRunning.value = true
                appendLine("[API TEST] Live provider connection test shuru ho raha hai...", kind = TerminalLineKind.INFO)
                val probe = brainRouter?.runLiveApiProbe()
                _isRunning.value = false
                if (probe == null) {
                    appendLine("[FAIL] BrainRouter unavailable.", isError = true)
                } else {
                    probe.onSuccess { t ->
                        appendLine(
                            "[PASS] ${t.providerLabel} (${t.modelName}) LIVE in ${t.latencyMs}ms",
                            kind = TerminalLineKind.SUCCESS
                        )
                        appendLine("Tokens : ${t.inputTokens} in / ${t.outputTokens} out")
                        appendLine("Reply  : ${t.replyPreview}", kind = TerminalLineKind.OUTPUT)
                    }.onFailure { err ->
                        appendLine("[FAIL] ${err.message ?: "API test failed"}", isError = true)
                    }
                }
                return true
            }

            lower == "ota status" -> {
                val ota = liveOtaConfigManager?.getSnapshot()
                if (ota == null) {
                    appendLine("Live OTA manager unavailable.", isError = true)
                } else {
                    appendLine("=== LIVE OTA CONFIG ===", kind = TerminalLineKind.HEADER)
                    appendLine("Config Ver : v${ota.configVersion}")
                    appendLine("Status     : ${ota.lastSyncStatus}", kind = TerminalLineKind.SUCCESS)
                    appendLine("Skills     : ${ota.dynamicSkills.size} active")
                    appendLine("Manifest   : ${ota.manifestUrl.ifBlank { "(not set)" }}")
                    appendLine("Release URL: ${ota.releaseCheckUrl.ifBlank { "(not set)" }}")
                }
                return true
            }

            lower == "ota sync" -> {
                val mgr = liveOtaConfigManager
                if (mgr == null) {
                    appendLine("Live OTA manager unavailable.", isError = true)
                    return true
                }
                _isRunning.value = true
                appendLine("[OTA] Live config sync shuru ho raha hai...", kind = TerminalLineKind.INFO)
                val res = mgr.syncNow()
                _isRunning.value = false
                res.onSuccess { msg -> appendLine("[SYNCED] $msg", kind = TerminalLineKind.SUCCESS) }
                    .onFailure { err -> appendLine("[FAIL] ${err.message}", isError = true) }
                return true
            }

            lower == "skill list" -> {
                val skills = liveOtaConfigManager?.getSnapshot()?.dynamicSkills.orEmpty()
                appendLine("=== LIVE DYNAMIC SKILLS (${skills.size}) ===", kind = TerminalLineKind.HEADER)
                skills.forEach { s ->
                    appendLine("  [${s.id}] ${s.title} | trigger: '${s.triggerPhrase}'")
                }
                return true
            }

            lower == "jarvis doctor" || lower == "jarvis status" -> {
                val prefs = repository.nameStore.getSnapshot()
                val keys = repository.keyVault.getSnapshot()
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val batteryOk = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val report = reaEccEngine?.buildJarvisDoctorReport(
                    prefs = prefs,
                    keys = keys,
                    isOnline = brainRouter?.isNetworkOnline() ?: false,
                    hasMicPerm = hasMic,
                    isBatteryIgnored = batteryOk,
                    isTermuxInstalled = isTermuxInstalled()
                ) ?: "Engine initializing..."
                report.lines().forEach { appendLine(it, kind = if (it.startsWith("===")) TerminalLineKind.HEADER else TerminalLineKind.OUTPUT) }
                return true
            }

            lower == "jarvis skills" -> {
                appendLine("=== OPENJARVIS / BABLU SKILLS ===", kind = TerminalLineKind.HEADER)
                appendLine("• jarvis ask <q>     — Cloud LLM / Gemini direct query")
                appendLine("• jarvis route <txt> — Offline vs Online routing preview")
                appendLine("• rea apps / inspect — Installed Android app & permission audit")
                appendLine("• rea repo <url>     — Live GitHub repo structure & install plan")
                appendLine("• rea-video <url>    — Hybrid ffmpeg / AI video lecture breakdown")
                appendLine("• ecc security/plan  — ECC audit, architecture plan, code review & TDD")
                return true
            }

            lower == "jarvis stats" -> {
                val prefs = repository.nameStore.getSnapshot()
                val monthTokens = repository.observeMonthlyTokens().first()
                val todayTokens = repository.observeTodayTokens().first()
                appendLine("=== TOKEN & BUDGET STATS ===", kind = TerminalLineKind.HEADER)
                appendLine("Today Used  : $todayTokens tokens")
                appendLine("Month Used  : $monthTokens / ${prefs.monthlyTokenLimit} tokens", kind = TerminalLineKind.SUCCESS)
                appendLine("Auto-Offline: ${if (prefs.autoOfflineAtLimit) "ON at 100%" else "OFF"}")
                return true
            }

            lower.startsWith("jarvis route ") -> {
                val query = trimmed.substringAfter("route ").trim()
                val prefs = repository.nameStore.getSnapshot()
                val parsed = OfflineCommandParser.parse(query, prefs.assistantName, prefs.ownerName)
                appendLine("Offline Parser Tool : ${parsed.toolCall?.tool?.key ?: "none (needs LLM)"}", kind = TerminalLineKind.INFO)
                appendLine("Preview Reply       : ${parsed.reply}")
                return true
            }

            lower.startsWith("jarvis ask ") -> {
                val prompt = trimmed.substringAfter("ask ").trim()
                runTerminalAiSkill("Jarvis Ask", "Reply concisely in Hinglish/English for terminal display (no markdown clutter).", prompt)
                return true
            }

            lower == "rea apps" || lower.startsWith("rea apps ") -> {
                val q = trimmed.removePrefix("rea apps").trim()
                val apps = reaEccEngine?.inspectInstalledApps(q, limit = 25).orEmpty()
                appendLine("=== INSTALLED APPS (${apps.size}) ===", kind = TerminalLineKind.HEADER)
                apps.forEach { a ->
                    appendLine("• ${a.label} (${a.packageName}) — v${a.versionName}, ${a.dangerousPermissions.size} sensitive perms")
                }
                appendLine("Tip: 'rea inspect <name>' chalakar permissions details dekhein.", kind = TerminalLineKind.INFO)
                return true
            }

            lower.startsWith("rea inspect ") -> {
                val q = trimmed.substringAfter("inspect ").trim()
                val match = reaEccEngine?.inspectInstalledApps(q, limit = 5)?.firstOrNull()
                if (match == null) {
                    appendLine("Koi matching app nahi mila: '$q'", isError = true)
                } else {
                    appendLine("=== REA INSPECT: ${match.label} ===", kind = TerminalLineKind.HEADER)
                    appendLine("Package   : ${match.packageName}")
                    appendLine("Version   : ${match.versionName} (targetSdk ${match.targetSdk})")
                    appendLine("APK Size  : ${String.format("%.2f", match.apkSizeMb)} MB")
                    appendLine("Total Perm: ${match.totalPermissions}")
                    appendLine("Sensitive : ${match.dangerousPermissions.joinToString(", ").ifBlank { "None" }}", kind = TerminalLineKind.SUCCESS)
                }
                return true
            }

            lower.startsWith("rea repo ") -> {
                val url = trimmed.substringAfter("repo ").trim()
                _isRunning.value = true
                val ghToken = repository?.keyVault?.getSnapshot()?.githubToken.orEmpty()
                val snapRes = reaEccEngine?.inspectGitHubRepoLive(url, ghToken)
                _isRunning.value = false
                snapRes?.onSuccess { s ->
                    appendLine("=== REA REPO: ${s.owner}/${s.repo} ===", kind = TerminalLineKind.HEADER)
                    appendLine("Stack   : ${s.detectedStack} | Stars: ${s.stars} | Forks: ${s.forks}")
                    appendLine("License : ${s.license}")
                    appendLine("Desc    : ${s.description}")
                    appendLine("Files   : ${s.topEntries.joinToString(", ").ifBlank { "(Repo empty ya no root files)" }}")
                }?.onFailure { err ->
                    appendLine("REA repo failed: ${err.message}", isError = true)
                }
                return true
            }

            lower.startsWith("rea analyze ") -> {
                val payload = trimmed.substringAfter("analyze ").trim()
                runTerminalAiSkill(
                    "REA Analyzer",
                    "You are morluto/rea style Reverse Engineering & Code/Log Assistant. Explain root cause, behavior, and next steps concisely.",
                    payload
                )
                return true
            }

            lower == "rea-video check" -> {
                val keys = repository.keyVault.getSnapshot()
                appendLine("=== REA-VIDEO READINESS ===", kind = TerminalLineKind.HEADER)
                appendLine("Home Server URL : ${keys.customBaseUrl.ifBlank { "Not configured (AI/Metadata fallback active)" }}")
                appendLine("Online LLM Key  : ${if (keys.hasAnyOnlineLlmKey()) "Ready" else "Missing"}")
                appendLine("Face/Dossier    : STRICTLY BLOCKED by safety policy")
                return true
            }

            lower.startsWith("rea-video ") -> {
                val url = trimmed.substringAfter("rea-video ").trim()
                _isRunning.value = true
                if (homeServerSkills != null && brainRouter != null) {
                    val res = homeServerSkills.analyzeVideoHybrid(context, url, null, "", brainRouter)
                    res.onSuccess { out ->
                        out.lines().forEach { appendLine(it, kind = TerminalLineKind.SUCCESS) }
                    }.onFailure { err ->
                        appendLine("rea-video error: ${err.message}", isError = true)
                    }
                } else {
                    appendLine("HomeServerSkills unavailable.", isError = true)
                }
                _isRunning.value = false
                return true
            }

            lower == "ecc security" -> {
                val prefs = repository.nameStore.getSnapshot()
                val keys = repository.keyVault.getSnapshot()
                val report = reaEccEngine?.buildEccSecurityReport(
                    prefs = prefs,
                    keys = keys,
                    isWhatsappAccessibilityEnabled = com.example.whatsapp.WhatsAppAccessibilityBridge.isServiceEnabled(context),
                    isNotificationListenerEnabled = com.example.notifications.BabluNotificationListenerService.isEnabled(context),
                    isCallScreeningEnabled = com.example.calls.BabluCallScreeningService.isCallScreeningRoleHeld(context)
                ) ?: "ECC engine unavailable."
                report.lines().forEach { line ->
                    val kind = when {
                        line.startsWith("===") -> TerminalLineKind.HEADER
                        line.startsWith("[PASS]") -> TerminalLineKind.SUCCESS
                        line.startsWith("[WARN]") -> TerminalLineKind.ERROR
                        else -> TerminalLineKind.OUTPUT
                    }
                    appendLine(line, kind = kind)
                }
                return true
            }

            lower.startsWith("ecc plan ") -> {
                val topic = trimmed.substringAfter("plan ").trim()
                runTerminalAiSkill(
                    "ECC /plan",
                    "You are affaan-m/ECC planner. Give a concise numbered implementation plan with Risks, Architecture, and Verification steps.",
                    topic
                )
                return true
            }

            lower.startsWith("ecc review ") -> {
                val code = trimmed.substringAfter("review ").trim()
                runTerminalAiSkill(
                    "ECC /code-review",
                    "You are affaan-m/ECC reviewer. Audit for bugs, security risks, edge cases, and cleaner fixes concisely.",
                    code
                )
                return true
            }

            lower.startsWith("ecc tdd ") -> {
                val feature = trimmed.substringAfter("tdd ").trim()
                runTerminalAiSkill(
                    "ECC /tdd",
                    "You are affaan-m/ECC TDD coach. List exact unit/integration test cases (happy path, failure, boundary) concisely.",
                    feature
                )
                return true
            }
        }
        return false
    }

    private suspend fun runTerminalAiSkill(skill: String, sysPrompt: String, userPrompt: String) {
        if (userPrompt.isBlank()) {
            appendLine("$skill: command ke baad apna topic/prompt likhein.", isError = true)
            return
        }
        if (reaEccEngine == null) {
            appendLine("AI engine unavailable.", isError = true)
            return
        }
        _isRunning.value = true
        appendLine("[$skill] Thinking...", kind = TerminalLineKind.INFO)
        val res = reaEccEngine.runLlmSkill(skill, sysPrompt, userPrompt)
        _isRunning.value = false
        res.onSuccess { text ->
            text.lines().forEach { appendLine(it, kind = TerminalLineKind.OUTPUT) }
        }.onFailure { err ->
            appendLine(err.message ?: "AI skill failed", isError = true)
        }
    }

    private fun executeInSandbox(cmd: String): Int {
        return try {
            val pb = ProcessBuilder("/system/bin/sh", "-c", cmd)
                .directory(workingDir)
                .redirectErrorStream(false)
            pb.environment()["HOME"] = sandboxDir.absolutePath
            pb.environment()["TMPDIR"] = sandboxDir.absolutePath
            val process = pb.start()
            activeProcess = process
            activeWriter = BufferedWriter(OutputStreamWriter(process.outputStream))

            val outReader = BufferedReader(InputStreamReader(process.inputStream))
            val errReader = BufferedReader(InputStreamReader(process.errorStream))

            val errThread = Thread {
                runCatching {
                    var line: String? = errReader.readLine()
                    while (line != null) {
                        appendLine(line, isError = true)
                        line = errReader.readLine()
                    }
                }
            }
            errThread.start()

            var outLine: String? = outReader.readLine()
            while (outLine != null) {
                appendLine(outLine)
                outLine = outReader.readLine()
            }
            errThread.join(1500)

            val code = process.waitFor()
            appendLine("[exit code: $code]", isError = code != 0, kind = if (code == 0) TerminalLineKind.SUCCESS else TerminalLineKind.ERROR)
            code
        } catch (e: Exception) {
            appendLine("Error: ${e.message ?: "Command failed"}", isError = true)
            -1
        } finally {
            runCatching { activeWriter?.close() }
            activeWriter = null
            activeProcess = null
        }
    }

    private fun launchTermuxCommand(cmd: String) {
        if (!isTermuxInstalled()) {
            appendLine("Termux installed nahi hai. F-Droid se Termux install karein ya built-in sandbox use karein.", isError = true)
            return
        }
        runCatching {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", cmd))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            }
            context.startService(intent)
            appendLine("Sent to Termux RUN_COMMAND bridge.", kind = TerminalLineKind.SUCCESS)
        }.onFailure { e ->
            appendLine("Termux bridge error: ${e.message}. Termux allow-external-apps=true enable karein.", isError = true)
        }
    }

    suspend fun inspectGitHubRepo(repoUrl: String): Result<RepoInstallPlan> = withContext(Dispatchers.IO) {
        val ref = com.example.ota.LiveOtaConfigManager.parseGitHubRepoRef(repoUrl)
            ?: return@withContext Result.failure(IllegalArgumentException("Valid GitHub URL ya owner/repo daalein (e.g. https://github.com/owner/repo)"))

        val owner = ref.first
        val repo = ref.second
        val normalized = "https://github.com/$owner/$repo"
        val ghToken = repository?.keyVault?.getSnapshot()?.githubToken.orEmpty()

        val hasPackageJson = checkRawFileExists(owner, repo, "package.json", ghToken)
        val hasPyproject = checkRawFileExists(owner, repo, "pyproject.toml", ghToken)
        val hasRequirements = checkRawFileExists(owner, repo, "requirements.txt", ghToken)

        val (stack, cmds) = when {
            hasPackageJson -> "Node.js (package.json)" to listOf(
                "git clone https://github.com/$owner/$repo.git",
                "cd $repo && npm install"
            )
            hasPyproject -> "Python (pyproject.toml)" to listOf(
                "git clone https://github.com/$owner/$repo.git",
                "cd $repo && pip install -e ."
            )
            hasRequirements -> "Python (requirements.txt)" to listOf(
                "git clone https://github.com/$owner/$repo.git",
                "cd $repo && pip install -r requirements.txt"
            )
            else -> "General Git Repo" to listOf(
                "git clone https://github.com/$owner/$repo.git",
                "cd $repo && ls -la"
            )
        }

        val note = if (repo.contains("video", ignoreCase = true) || repo.contains("rea", ignoreCase = true) || repo.contains("ghidra", ignoreCase = true)) {
            "4 GB RAM warning: Heavy audio/video or Ghidra/IDA tools home server par chalayein, phone par nahi."
        } else {
            "Android 10+ W^X note: Downloaded binaries Termux bridge ke through hi execute honge."
        }

        Result.success(
            RepoInstallPlan(
                repoUrl = normalized,
                repoName = "$owner/$repo",
                detectedStack = stack,
                suggestedCommands = cmds,
                hardwareNote = note
            )
        )
    }

    private fun checkRawFileExists(owner: String, repo: String, file: String, ghToken: String): Boolean {
        for (branch in listOf("main", "master")) {
            val apiUrl = "https://api.github.com/repos/$owner/$repo/contents/$file?ref=$branch"
            val apiReqBuilder = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Bablu-Android-Assistant")
                .head()
            if (ghToken.isNotBlank()) apiReqBuilder.header("Authorization", "Bearer ${ghToken.trim()}")
            if (runCatching { http.newCall(apiReqBuilder.build()).execute().use { it.isSuccessful } }.getOrDefault(false)) {
                return true
            }

            val reqBuilder = Request.Builder()
                .url("https://raw.githubusercontent.com/$owner/$repo/$branch/$file")
                .head()
            if (ghToken.isNotBlank()) reqBuilder.header("Authorization", "Bearer ${ghToken.trim()}")
            if (runCatching { http.newCall(reqBuilder.build()).execute().use { it.isSuccessful } }.getOrDefault(false)) {
                return true
            }
        }
        return false
    }

    fun stopActiveProcess() {
        runCatching { activeWriter?.close() }
        activeWriter = null
        runCatching { activeProcess?.destroyForcibly() }
        activeProcess = null
        activeJob?.cancel()
        activeJob = null
        _isRunning.value = false
    }

    fun clearOutput() {
        _outputLines.value = emptyList()
    }

    private fun appendLine(
        text: String,
        isError: Boolean = false,
        isCommand: Boolean = false,
        kind: TerminalLineKind = when {
            isError -> TerminalLineKind.ERROR
            isCommand -> TerminalLineKind.COMMAND
            else -> TerminalLineKind.OUTPUT
        }
    ) {
        val current = _outputLines.value
        val next = (current + TerminalLine(text = text, isError = isError, isCommand = isCommand, kind = kind)).takeLast(250)
        _outputLines.value = next
    }
}
