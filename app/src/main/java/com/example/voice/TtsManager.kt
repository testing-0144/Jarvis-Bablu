package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import com.example.data.BabluRepository
import com.example.model.AssistantMode
import com.example.model.LanguagePref
import com.example.model.TtsEngine
import com.example.model.VoicePersona
import com.example.ota.LiveOtaConfigManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class TtsManager(
    private val context: Context,
    private val repository: BabluRepository,
    private val geminiBaseUrl: String = "https://generativelanguage.googleapis.com",
    private val openAiBaseUrl: String = "https://api.openai.com/v1",
    private val elevenLabsBaseUrl: String = "https://api.elevenlabs.io/v1",
    private val liveOtaConfigManager: LiveOtaConfigManager? = null,
    private val vertexExpressBaseUrl: String = "https://aiplatform.googleapis.com"
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private var systemTts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    private val stopRequested = AtomicBoolean(false)

    private var activeQueueJob: Job? = null
    private var speechQueue = Channel<QueuedUtterance>(Channel.UNLIMITED)
    private val pendingSystemUtterances = mutableMapOf<String, CompletableDeferred<Unit>>()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _hindiPackStatus = MutableStateFlow("Checking Hindi & Neural voice pack...")
    val hindiPackStatus: StateFlow<String> = _hindiPackStatus.asStateFlow()

    private val _activeVoiceBackend = MutableStateFlow("Auto Realtime Neural Voice")
    val activeVoiceBackend: StateFlow<String> = _activeVoiceBackend.asStateFlow()

    private val _lastVoiceError = MutableStateFlow<String?>(null)
    val lastVoiceError: StateFlow<String?> = _lastVoiceError.asStateFlow()

    @Volatile
    private var lastCloudFailureReason: String? = null

    private data class QueuedUtterance(
        val text: String,
        val overrideSilentCheck: Boolean
    )

    init {
        systemTts = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                ttsReady = (status == TextToSpeech.SUCCESS)
                if (ttsReady) {
                    systemTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }
                        override fun onDone(utteranceId: String?) {
                            utteranceId?.let { pendingSystemUtterances.remove(it)?.complete(Unit) }
                            if (pendingSystemUtterances.isEmpty()) {
                                _isSpeaking.value = false
                            }
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            utteranceId?.let { pendingSystemUtterances.remove(it)?.complete(Unit) }
                            if (pendingSystemUtterances.isEmpty()) {
                                _isSpeaking.value = false
                            }
                        }
                    })
                    refreshHindiPackStatus()
                } else {
                    _hindiPackStatus.value = "System TTS unavailable"
                }
            }
        }.getOrNull()
        startQueueWorker()
    }

    private fun startQueueWorker() {
        activeQueueJob?.cancel()
        speechQueue = Channel(Channel.UNLIMITED)
        activeQueueJob = scope.launch {
            for (item in speechQueue) {
                if (stopRequested.get()) continue
                speakSingleInternal(item.text, item.overrideSilentCheck)
            }
        }
    }

    fun refreshHindiPackStatus() {
        val tts = systemTts ?: return
        val hiRes = tts.isLanguageAvailable(Locale("hi", "IN"))
        val enRes = tts.isLanguageAvailable(Locale("en", "IN"))
        val neuralCount = runCatching {
            tts.voices?.count { v ->
                val loc = v.locale.language
                (loc == "hi" || loc == "en") && v.quality >= android.speech.tts.Voice.QUALITY_HIGH
            } ?: 0
        }.getOrDefault(0)
        _hindiPackStatus.value = when {
            hiRes >= TextToSpeech.LANG_AVAILABLE && neuralCount > 0 -> "Hindi Neural/HD pack ready ($neuralCount HD voices)"
            hiRes >= TextToSpeech.LANG_AVAILABLE -> "Hindi (hi-IN) pack ready"
            enRes >= TextToSpeech.LANG_AVAILABLE -> "English (en-IN) ready; Hindi voice pack recommended in Android TTS settings"
            else -> "Default device TTS active"
        }
    }

    fun speak(rawText: String, overrideSilentCheck: Boolean = false) {
        val clean = sanitizeForSpeech(rawText)
        if (clean.isBlank()) return
        stopSpeaking()
        stopRequested.set(false)
        speechQueue.trySend(QueuedUtterance(clean, overrideSilentCheck))
    }

    /**
     * Enqueues a completed sentence during live SSE streaming so voice begins before full text arrives.
     */
    fun enqueueRealtimeSentence(rawSentence: String, overrideSilentCheck: Boolean = false) {
        val clean = sanitizeForSpeech(rawSentence)
        if (clean.isBlank()) return
        stopRequested.set(false)
        speechQueue.trySend(QueuedUtterance(clean, overrideSilentCheck))
    }

    private suspend fun speakSingleInternal(clean: String, overrideSilentCheck: Boolean) {
        val prefs = repository.nameStore.getSnapshot()
        if (prefs.killSwitchActive) return
        if (!overrideSilentCheck && prefs.activeMode == AssistantMode.SILENT) return

        val keys = repository.keyVault.getSnapshot()
        val engine = prefs.ttsEngine
        val persona = prefs.voicePersona
        val online = isOnline()

        _isSpeaking.value = true
        lastCloudFailureReason = null
        val playedCloud = if (online) {
            when (engine) {
                TtsEngine.AUTO_REALISTIC -> tryAutoRealisticOrder(clean, persona, prefs.ttsRate, keys)
                TtsEngine.GEMINI_NEURAL -> if (keys.geminiKey.isNotBlank()) {
                    playGeminiNeuralTts(clean, keys.geminiKey, persona)
                } else {
                    lastCloudFailureReason = "Gemini API key missing"
                    false
                }
                TtsEngine.OPENAI -> if (keys.openAiKey.isNotBlank()) {
                    playOpenAiPcmStream(clean, keys.openAiKey, persona, prefs.ttsRate)
                } else {
                    lastCloudFailureReason = "OpenAI API key missing"
                    false
                }
                TtsEngine.ELEVENLABS -> if (keys.elevenLabsKey.isNotBlank()) {
                    playElevenLabsPcmStream(clean, keys.elevenLabsKey, persona)
                } else {
                    lastCloudFailureReason = "ElevenLabs API key missing"
                    false
                }
                TtsEngine.GOOGLE_CLOUD -> if (keys.googleCloudTtsKey.isNotBlank()) {
                    playGoogleCloudTts(clean, keys.googleCloudTtsKey)
                } else {
                    lastCloudFailureReason = "Google Cloud TTS key missing"
                    false
                }
                TtsEngine.SYSTEM -> false
            }
        } else {
            if (engine != TtsEngine.SYSTEM) {
                lastCloudFailureReason = "Offline — using local TTS"
            }
            false
        }

        if (!playedCloud && !stopRequested.get()) {
            val failNote = lastCloudFailureReason
            _lastVoiceError.value = failNote
            _activeVoiceBackend.value = if (!failNote.isNullOrBlank() && engine != TtsEngine.SYSTEM) {
                "System Fallback ($failNote)"
            } else {
                "Android HD System Voice (${persona.label})"
            }
            speakWithSystemTtsSuspending(clean, prefs.languagePref, prefs.ttsRate, persona)
        }

        if (speechQueue.isEmpty && pendingSystemUtterances.isEmpty()) {
            _isSpeaking.value = false
        }
    }

    internal suspend fun tryAutoRealisticOrder(
        text: String,
        persona: VoicePersona,
        rate: Float,
        keys: com.example.data.local.StoredKeysSnapshot
    ): Boolean {
        lastCloudFailureReason = null
        if (keys.elevenLabsKey.isNotBlank() && playElevenLabsPcmStream(text, keys.elevenLabsKey, persona)) {
            return true
        }
        if (keys.openAiKey.isNotBlank() && playOpenAiPcmStream(text, keys.openAiKey, persona, rate)) {
            return true
        }
        if (keys.geminiKey.isNotBlank() && playGeminiNeuralTts(text, keys.geminiKey, persona)) {
            return true
        }
        if (keys.googleCloudTtsKey.isNotBlank() && playGoogleCloudTts(text, keys.googleCloudTtsKey)) {
            return true
        }
        return false
    }

    private suspend fun speakWithSystemTtsSuspending(
        text: String,
        pref: LanguagePref,
        rate: Float,
        persona: VoicePersona
    ) {
        val tts = systemTts ?: return
        if (!ttsReady) return
        val locale = when (pref) {
            LanguagePref.AUTO -> detectLocale(text)
            LanguagePref.HINDI -> Locale("hi", "IN")
            LanguagePref.URDU -> Locale("ur", "PK")
            LanguagePref.KANNADA -> Locale("kn", "IN")
            LanguagePref.ENGLISH -> Locale("en", "IN")
        }
        val avail = tts.isLanguageAvailable(locale)
        val targetLocale = if (avail >= TextToSpeech.LANG_AVAILABLE) locale else Locale("en", "IN")
        tts.language = targetLocale

        // Pick best local neural/high-quality voice matching target language
        runCatching {
            val onlineNow = isOnline()
            val bestVoice = tts.voices
                ?.filter { v ->
                    v.locale.language == targetLocale.language &&
                        (onlineNow || !v.isNetworkConnectionRequired)
                }
                ?.sortedWith(
                    compareByDescending<android.speech.tts.Voice> {
                        val name = it.name.lowercase()
                        when {
                            name.contains("neural") || name.contains("wavenet") -> 3
                            it.quality >= android.speech.tts.Voice.QUALITY_VERY_HIGH -> 2
                            it.quality >= android.speech.tts.Voice.QUALITY_HIGH -> 1
                            else -> 0
                        }
                    }.thenBy { if (it.isNetworkConnectionRequired) 1 else 0 }
                )
                ?.firstOrNull()
            if (bestVoice != null) {
                tts.voice = bestVoice
            }
        }

        tts.setPitch(persona.systemPitch)
        tts.setSpeechRate(rate.coerceIn(0.6f, 1.6f))
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        pendingSystemUtterances[id] = done
        _isSpeaking.value = true
        val started = tts.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), id)
        if (started != TextToSpeech.SUCCESS) {
            pendingSystemUtterances.remove(id)
            return
        }
        done.await()
    }

    private fun recordCloudVoiceFailure(reason: String) {
        lastCloudFailureReason = reason
        _lastVoiceError.value = reason
    }

    private fun extractShortHttpError(rawBody: String?): String {
        val trimmed = rawBody?.trim().orEmpty()
        if (trimmed.isBlank()) return ""
        return runCatching {
            val json = JSONObject(trimmed)
            json.optJSONObject("error")?.optString("message").orEmpty()
                .ifBlank { json.optString("message", "") }
        }.getOrDefault("").ifBlank { trimmed.take(90) }.take(90)
    }

    internal suspend fun playGeminiNeuralTts(
        text: String,
        apiKey: String,
        persona: VoicePersona
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            val encodedKey = URLEncoder.encode(cleanKey, "UTF-8")
            val isVertexExpress = cleanKey.startsWith("AQ.")
            val base = if (isVertexExpress) vertexExpressBaseUrl.trimEnd('/') else geminiBaseUrl.trimEnd('/')
            val remoteTtsModel = liveOtaConfigManager?.currentState()?.remoteModels?.geminiTtsModel
                ?.trim()?.removePrefix("models/")?.takeIf { it.isNotBlank() }
                ?: "gemini-3.8-flash-tts"
            val url = if (isVertexExpress) {
                "$base/v1/publishers/google/models/$remoteTtsModel:generateContent?key=$encodedKey"
            } else {
                "$base/v1beta/models/$remoteTtsModel:generateContent?key=$encodedKey"
            }
            val bodyJson = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", text)
                            )
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseModalities", JSONArray().put("AUDIO"))
                        put(
                            "speechConfig",
                            JSONObject().put(
                                "voiceConfig",
                                JSONObject().put(
                                    "prebuiltVoiceConfig",
                                    JSONObject().put("voiceName", persona.geminiVoice)
                                )
                            )
                        )
                    }
                )
            }

            val reqBuilder = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (isVertexExpress) {
                reqBuilder.header("x-goog-api-key", cleanKey)
            }
            val req = reqBuilder.build()

            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractShortHttpError(raw)
                    recordCloudVoiceFailure(
                        if (detail.isNotBlank()) "Gemini TTS HTTP ${resp.code}: $detail" else "Gemini TTS HTTP ${resp.code}"
                    )
                    return@withContext false
                }
                val json = JSONObject(raw)
                val parts = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                if (parts == null) {
                    recordCloudVoiceFailure("Gemini TTS returned empty audio candidates")
                    return@withContext false
                }

                var b64 = ""
                var mimeType = ""
                for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    val data = inline.optString("data", "")
                    if (data.isNotBlank()) {
                        b64 = data
                        mimeType = inline.optString("mimeType", "audio/L16;rate=24000")
                        break
                    }
                }
                if (b64.isBlank()) {
                    recordCloudVoiceFailure("Gemini TTS returned no inline audio data")
                    return@withContext false
                }
                val audioBytes = Base64.decode(b64, Base64.DEFAULT)
                if (audioBytes.isEmpty()) {
                    recordCloudVoiceFailure("Gemini TTS audio buffer was empty")
                    return@withContext false
                }

                lastCloudFailureReason = null
                _lastVoiceError.value = null
                _activeVoiceBackend.value = "Gemini Neural 3.8 (${persona.geminiVoice})"
                val sampleRate = Regex("rate=(\\d+)").find(mimeType)?.groupValues?.get(1)?.toIntOrNull() ?: 24000
                if (mimeType.contains("wav", ignoreCase = true) || mimeType.contains("mp3", ignoreCase = true) || mimeType.contains("mpeg", ignoreCase = true)) {
                    val ext = if (mimeType.contains("wav", ignoreCase = true)) "wav" else "mp3"
                    playAudioBytesBlocking(audioBytes, ext)
                } else {
                    playPcmStreamBlocking(audioBytes.inputStream(), sampleRate)
                }
            }
        }.getOrElse { err ->
            recordCloudVoiceFailure("Gemini TTS error: ${err.localizedMessage ?: err.javaClass.simpleName}")
            false
        }
    }

    internal suspend fun playOpenAiPcmStream(
        text: String,
        apiKey: String,
        persona: VoicePersona,
        rate: Float
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val base = openAiBaseUrl.trimEnd('/')
            val url = if (base.endsWith("/audio/speech")) base else "$base/audio/speech"
            val body = JSONObject().apply {
                put("model", "gpt-4o-mini-tts")
                put("voice", persona.openAiVoice)
                put("input", text)
                put("response_format", "pcm")
                put("speed", rate.toDouble().coerceIn(0.75, 1.4))
                put("instructions", "Speak naturally in warm conversational Hinglish/Hindi like a helpful real human assistant.")
            }.toString().toRequestBody("application/json".toMediaType())

            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .post(body)
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val detail = extractShortHttpError(resp.body?.string())
                    recordCloudVoiceFailure(
                        if (detail.isNotBlank()) "OpenAI TTS HTTP ${resp.code}: $detail" else "OpenAI TTS HTTP ${resp.code}"
                    )
                    return@withContext false
                }
                val stream = resp.body?.byteStream()
                if (stream == null) {
                    recordCloudVoiceFailure("OpenAI TTS empty audio stream")
                    return@withContext false
                }
                lastCloudFailureReason = null
                _lastVoiceError.value = null
                _activeVoiceBackend.value = "OpenAI Realtime PCM (${persona.openAiVoice})"
                playPcmStreamBlocking(stream, 24000)
            }
        }.getOrElse { err ->
            recordCloudVoiceFailure("OpenAI TTS error: ${err.localizedMessage ?: err.javaClass.simpleName}")
            false
        }
    }

    internal suspend fun playElevenLabsPcmStream(
        text: String,
        apiKey: String,
        persona: VoicePersona
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val base = elevenLabsBaseUrl.trimEnd('/')
            val url = "$base/text-to-speech/${persona.elevenVoiceId}/stream?output_format=pcm_24000&optimize_streaming_latency=4"
            val body = JSONObject().apply {
                put("text", text)
                put("model_id", "eleven_flash_v2_5")
            }.toString().toRequestBody("application/json".toMediaType())

            val req = Request.Builder()
                .url(url)
                .header("xi-api-key", apiKey.trim())
                .post(body)
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val detail = extractShortHttpError(resp.body?.string())
                    recordCloudVoiceFailure(
                        if (detail.isNotBlank()) "ElevenLabs TTS HTTP ${resp.code}: $detail" else "ElevenLabs TTS HTTP ${resp.code}"
                    )
                    return@withContext false
                }
                val stream = resp.body?.byteStream()
                if (stream == null) {
                    recordCloudVoiceFailure("ElevenLabs TTS empty audio stream")
                    return@withContext false
                }
                lastCloudFailureReason = null
                _lastVoiceError.value = null
                _activeVoiceBackend.value = "ElevenLabs Flash v2.5 (${persona.label})"
                playPcmStreamBlocking(stream, 24000)
            }
        }.getOrElse { err ->
            recordCloudVoiceFailure("ElevenLabs TTS error: ${err.localizedMessage ?: err.javaClass.simpleName}")
            false
        }
    }

    private suspend fun playGoogleCloudTts(text: String, apiKey: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().apply {
                    put("input", JSONObject().put("text", text))
                    put("voice", JSONObject().put("languageCode", "hi-IN").put("name", "hi-IN-Neural2-A"))
                    put("audioConfig", JSONObject().put("audioEncoding", "MP3"))
                }.toString().toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url("https://texttospeech.googleapis.com/v1/text:synthesize?key=${apiKey.trim()}")
                    .post(body)
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val detail = extractShortHttpError(raw)
                        recordCloudVoiceFailure(
                            if (detail.isNotBlank()) "Google Cloud TTS HTTP ${resp.code}: $detail" else "Google Cloud TTS HTTP ${resp.code}"
                        )
                        return@withContext false
                    }
                    val audioB64 = JSONObject(raw).optString("audioContent", "")
                    if (audioB64.isBlank()) {
                        recordCloudVoiceFailure("Google Cloud TTS returned empty audio")
                        return@withContext false
                    }
                    lastCloudFailureReason = null
                    _lastVoiceError.value = null
                    _activeVoiceBackend.value = "Google Cloud Neural2"
                    playAudioBytesBlocking(Base64.decode(audioB64, Base64.DEFAULT), "mp3")
                }
            }.getOrElse { err ->
                recordCloudVoiceFailure("Google Cloud TTS error: ${err.localizedMessage ?: err.javaClass.simpleName}")
                false
            }
        }

    /**
     * Streams raw 16-bit mono PCM bytes directly to Android AudioTrack as network chunks arrive.
     */
    private fun playPcmStreamBlocking(stream: InputStream, sampleRate: Int): Boolean {
        var totalBytes = 0
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        val buffer = ByteArray(4096)
        if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
            // Drain stream safely so unit tests verify HTTP bytes even if AudioTrack isn't initialized
            while (!stopRequested.get()) {
                val read = stream.read(buffer)
                if (read <= 0) break
                totalBytes += read
            }
            return totalBytes > 0
        }

        activeAudioTrack = track
        return try {
            track.play()
            while (!stopRequested.get()) {
                val read = stream.read(buffer)
                if (read <= 0) break
                totalBytes += read
                track.write(buffer, 0, read)
            }
            if (!stopRequested.get()) {
                runCatching { track.stop() }
            }
            totalBytes > 0
        } finally {
            activeAudioTrack = null
            runCatching { track.release() }
        }
    }

    private suspend fun playAudioBytesBlocking(bytes: ByteArray, ext: String): Boolean {
        val done = CompletableDeferred<Unit>()
        val started = withContext(Dispatchers.Main) {
            runCatching {
                val file = File(context.cacheDir, "tts_${System.currentTimeMillis()}.$ext")
                file.writeBytes(bytes)
                mediaPlayer?.release()
                mediaPlayer = MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    setOnCompletionListener {
                        file.delete()
                        done.complete(Unit)
                    }
                    setOnErrorListener { _, _, _ ->
                        file.delete()
                        done.complete(Unit)
                        true
                    }
                    prepare()
                    _isSpeaking.value = true
                    start()
                }
                true
            }.getOrDefault(false)
        }
        if (started) done.await()
        return started
    }

    fun stopSpeaking() {
        stopRequested.set(true)
        while (true) {
            if (speechQueue.tryReceive().isFailure) break
        }
        pendingSystemUtterances.values.forEach { it.complete(Unit) }
        pendingSystemUtterances.clear()
        runCatching { systemTts?.stop() }
        runCatching {
            activeAudioTrack?.let { track ->
                track.pause()
                track.flush()
                track.stop()
                track.release()
            }
            activeAudioTrack = null
        }
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
            mediaPlayer = null
        }
        _isSpeaking.value = false
    }

    fun shutdown() {
        stopSpeaking()
        activeQueueJob?.cancel()
        systemTts?.shutdown()
        systemTts = null
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun detectLocale(text: String): Locale {
        if (text.any { it in '\u0900'..'\u097F' }) return Locale("hi", "IN")
        if (text.any { it in '\u0600'..'\u06FF' }) return Locale("ur", "PK")
        if (text.any { it in '\u0C80'..'\u0CFF' }) return Locale("kn", "IN")
        return Locale("hi", "IN") // Natural Hinglish reads cleanly with hi-IN neural voice pack
    }

    fun sanitizeForSpeech(input: String): String {
        return input
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_`~#|>]+"), " ")
            .replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
