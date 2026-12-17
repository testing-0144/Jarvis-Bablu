package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Gemini Live (realtime speech-to-speech). RECORD_AUDIO permission pehle le lena.
 * Ek object = ek session. Dobara baat karne ke liye naya object banao.
 * Callbacks background thread par aate hain.
 */
class GeminiLiveClient(
    private val apiKey: String,
    private val voice: String = "Kore",
    private val systemPrompt: String = "Tum Bablu ho. Short, natural Hinglish me baat karo.",
    private val modelName: String = "models/gemini-3.8-live",
    private val onStatus: (String) -> Unit = {}
) {
    private val http = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    private val player = Executors.newSingleThreadExecutor()
    private var socket: WebSocket? = null
    private var track: AudioTrack? = null

    @Volatile
    private var running = false

    @Volatile
    private var turn = 0

    fun start() {
        if (running) return
        running = true
        onStatus("Connecting Gemini Live...")
        track = runCatching {
            val minOut = AudioTrack.getMinBufferSize(
                24000,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(24000)
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(24000)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minOut, 48000))
                .build()
                .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
                ?.also { it.play() }
        }.getOrNull()

        val url = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"

        socket = http.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val speech = JSONObject().put(
                        "voiceConfig",
                        JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))
                    )
                    val normalizedModel = if (modelName.startsWith("models/")) modelName else "models/$modelName"
                    val setup = JSONObject()
                        .put("model", normalizedModel)
                        .put(
                            "generationConfig",
                            JSONObject()
                                .put("responseModalities", JSONArray().put("AUDIO"))
                                .put("speechConfig", speech)
                        )
                        .put(
                            "systemInstruction",
                            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                        )
                    webSocket.send(JSONObject().put("setup", setup).toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) = handle(webSocket, text)
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) = handle(webSocket, bytes.utf8())

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onStatus("Error: ${response?.code ?: ""} ${t.message ?: "Connection failed"}")
                    stop()
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    onStatus("Band hua: $code $reason")
                    stop()
                }
            }
        )
    }

    private fun handle(ws: WebSocket, raw: String) {
        if (!running) return
        val msg = runCatching { JSONObject(raw) }.getOrNull() ?: return
        if (msg.has("setupComplete")) {
            onStatus("Connected, bolo")
            startMic(ws)
            return
        }
        val content = msg.optJSONObject("serverContent") ?: return
        if (content.optBoolean("interrupted")) {
            // User beech me bola: purana audio turant roko
            turn++
            runCatching { track?.apply { pause(); flush(); play() } }
        }
        val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts") ?: return
        for (i in 0 until parts.length()) {
            val data = parts.optJSONObject(i)?.optJSONObject("inlineData")?.optString("data").orEmpty()
            if (data.isEmpty()) continue
            val pcm = Base64.decode(data, Base64.DEFAULT)
            val myTurn = turn
            if (!player.isShutdown) {
                player.execute {
                    if (running && myTurn == turn) {
                        runCatching { track?.write(pcm, 0, pcm.size) }
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMic(ws: WebSocket) = thread(name = "gemini-live-mic") {
        val min = AudioRecord.getMinBufferSize(
            16000,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val mic = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, 6400)
            )
        }.getOrNull()

        if (mic == null || mic.state != AudioRecord.STATE_INITIALIZED) {
            onStatus("Error: Mic initialize nahi hua")
            runCatching { mic?.release() }
            stop()
            return@thread
        }

        try {
            mic.startRecording()
            val buf = ByteArray(3200) // 100 ms
            while (running) {
                val n = mic.read(buf, 0, buf.size)
                if (n <= 0) break
                val audio = JSONObject()
                    .put("data", Base64.encodeToString(buf, 0, n, Base64.NO_WRAP))
                    .put("mimeType", "audio/pcm;rate=16000")
                val payload = JSONObject().put(
                    "realtimeInput",
                    JSONObject().put("mediaChunks", JSONArray().put(audio))
                )
                ws.send(payload.toString())
            }
        } catch (ex: Exception) {
            if (running) onStatus("Error: ${ex.message ?: "Mic stream stopped"}")
        } finally {
            runCatching { mic.stop() }
            runCatching { mic.release() }
        }
    }

    fun stop() {
        running = false
        turn++
        runCatching { socket?.close(1000, "bye") }
        socket = null
        runCatching { track?.pause(); track?.flush(); track?.stop(); track?.release() }
        track = null
        runCatching { player.shutdownNow() }
    }
}
