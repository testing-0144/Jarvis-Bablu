package com.example

import android.app.Application
import com.example.brain.BrainRouter
import com.example.brain.HomeServerSkills
import com.example.data.BabluRepository
import com.example.files.SafFileAssistant
import com.example.location.GeofenceManager
import com.example.ota.LiveOtaConfigManager
import com.example.schedule.BriefingScheduler
import com.example.terminal.ReaEccEngine
import com.example.terminal.TerminalRunner
import com.example.tools.PhoneToolExecutor
import com.example.voice.TtsManager
import com.example.voice.VoiceRecognizerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BabluApplication : Application() {
    lateinit var repository: BabluRepository
        private set
    lateinit var safFileAssistant: SafFileAssistant
        private set
    lateinit var homeServerSkills: HomeServerSkills
        private set
    lateinit var liveOtaConfigManager: LiveOtaConfigManager
        private set
    lateinit var brainRouter: BrainRouter
        private set
    lateinit var geofenceManager: GeofenceManager
        private set
    lateinit var toolExecutor: PhoneToolExecutor
        private set
    lateinit var ttsManager: TtsManager
        private set
    lateinit var voiceRecognizer: VoiceRecognizerManager
        private set
    lateinit var reaEccEngine: ReaEccEngine
        private set
    lateinit var terminalRunner: TerminalRunner
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repository = BabluRepository(this)
        safFileAssistant = SafFileAssistant(this)
        homeServerSkills = HomeServerSkills(repository)
        liveOtaConfigManager = LiveOtaConfigManager(this, repository.keyVault)
        brainRouter = BrainRouter(this, repository, safFileAssistant, liveOtaConfigManager = liveOtaConfigManager)
        geofenceManager = GeofenceManager(this, repository)
        toolExecutor = PhoneToolExecutor(this, repository, geofenceManager, safFileAssistant)
        ttsManager = TtsManager(this, repository, liveOtaConfigManager = liveOtaConfigManager)
        voiceRecognizer = VoiceRecognizerManager(this, ttsManager)
        reaEccEngine = ReaEccEngine(this, brainRouter)
        terminalRunner = TerminalRunner(
            context = this,
            repository = repository,
            brainRouter = brainRouter,
            homeServerSkills = homeServerSkills,
            safFileAssistant = safFileAssistant,
            reaEccEngine = reaEccEngine,
            liveOtaConfigManager = liveOtaConfigManager
        )

        appScope.launch {
            val prefs = repository.nameStore.getSnapshot()
            BriefingScheduler.scheduleDailyBriefing(
                context = this@BabluApplication,
                hour = prefs.briefingHour,
                minute = prefs.briefingMinute,
                enabled = prefs.briefingEnabled && !prefs.killSwitchActive
            )
            liveOtaConfigManager.ensureDefaultRepoSeededIfUnset()
            val ota = liveOtaConfigManager.getSnapshot()
            if (ota.autoSyncOnLaunch && (ota.manifestUrl.isNotBlank() || ota.releaseCheckUrl.isNotBlank())) {
                liveOtaConfigManager.syncNow()
            }
        }
    }

    override fun onTerminate() {
        ttsManager.shutdown()
        voiceRecognizer.destroy()
        terminalRunner.stopActiveProcess()
        super.onTerminate()
    }
}
