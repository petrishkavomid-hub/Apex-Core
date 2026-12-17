package com.apex.assistant.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.apex.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null
    @Volatile private var speaking = false
    var isListening = false
        private set

            private val refVoiceUrl = String(Base64.decode("aHR0cHM6Ly9yYXcuZ2l0aHVidXNlcmNvbnRlbnQuY29tL3BldHJpc2hrYXZvbWlkLWh1Yi9BcGV4LUNvcmUvbWFpbi92b2ljZV9yZWYubXAz", Base64.DEFAULT))
        
    init {
        tts = TextToSpeech(act) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                tts?.setPitch(0.82f)
                tts?.setSpeechRate(0.95f)
                ttsReady = true
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { speaking = true }
            override fun onDone(id: String?) { speaking = false; onDoneSpeaking() }
            override fun onError(id: String?) { speaking = false; onDoneSpeaking() }
        })
    }

    private fun tryCloneVoice(clean: String): File? {
        
                    val spaces = listOf(
            String(Base64.decode("aHR0cHM6Ly9jb3F1aS14dHRzLmhmLnNwYWNl", Base64.DEFAULT)),
            String(Base64.decode("aHR0cHM6Ly9maXNoYXVkaW8tZmlzaC1zcGVlY2gtMS5oZi5zcGFjZQ==", Base64.DEFAULT))
        )
                    
            try {
                val payload = JSONObject().put("data", JSONArray().apply {
                    put(clean)
                    put("ru")
                    put(JSONObject().put("path", refVoiceUrl))
                    put(JSONObject().put("path", refVoiceUrl))
                    put(true)
                    put(false)
                    put(false)
                    put(true)
                }).toString()

                val callConn = (URL("$base/call/predict").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 4000
                    readTimeout = 6000
                    setRequestProperty("Content-Type", "application/json")
                }
                DataOutputStream(callConn.outputStream).use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (callConn.responseCode !in 200..299) continue
                val eventId = JSONObject(callConn.inputStream.bufferedReader().readText()).optString("event_id", "")
                if (eventId.isBlank()) continue

                val resConn = (URL("$base/call/predict/$eventId").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 14000
                }
                if (resConn.responseCode !in 200..299) continue
                val sse = resConn.inputStream.bufferedReader().readText()
                val audioUrl = Regex("\"url\"\\s*:\\s*\"(https?://[^\"]+)\"").find(sse)?.groupValues?.get(1) ?: continue

                val dl = (URL(audioUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 8000
                }
                if (dl.responseCode in 200..299) {
                    val outFile = File(act.cacheDir, "apex_clone.wav")
                    dl.inputStream.use { inp -> FileOutputStream(outFile).use { out -> inp.copyTo(out) } }
                    if (outFile.length() > 1200) return outFile
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun buildStreamVoiceUrl(q: String): String {
        val host = String(Base64.decode("aHR0cHM6Ly90cmFuc2xhdGUuZ29vZ2xlYXBpcy5jb20vdHJhbnNsYXRlX3R0cz9pZT1VVEYtOCZjbGllbnQ9Z3R4JnRsPXJ1JnE9", Base64.DEFAULT))
        return host + URLEncoder.encode(q, "UTF-8")
    }

    fun speak(text: String) {
        stopSpeak()
        speaking = true
        val clean = text.replace(Regex("[*#_`]"), "").trim()
        if (clean.isEmpty()) { speaking = false; onDoneSpeaking(); return }
        thread {
            val part = clean.take(360)
            val cloned = tryCloneVoice(part)
            if (cloned != null && speaking) {
                playAudioFile(cloned, clean)
                return@thread
            }
            try {
                val conn = (URL(buildStreamVoiceUrl(part)).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                if (conn.responseCode in 200..299) {
                    val tmp = File(act.cacheDir, "apex_reply.mp3")
                    conn.inputStream.use { inp -> FileOutputStream(tmp).use { out -> inp.copyTo(out) } }
                    if (tmp.length() > 600 && speaking) {
                        playAudioFile(tmp, clean)
                        return@thread
                    }
                }
            } catch (_: Exception) {}
            act.runOnUiThread { fallbackTts(clean) }
        }
    }

    private fun playAudioFile(file: File, cleanFallback: String) {
        act.runOnUiThread {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    setDataSource(file.absolutePath)
                    setOnCompletionListener { speaking = false; onDoneSpeaking() }
                    setOnErrorListener { _, _, _ -> speaking = false; onDoneSpeaking(); true }
                    prepare()
                    start()
                }
            } catch (_: Exception) { fallbackTts(cleanFallback) }
        }
    }
    private fun fallbackTts(clean: String) {
        if (!ttsReady) { speaking = false; onDoneSpeaking(); return }
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_utterance")
    }

    fun stopSpeak() {
        speaking = false
        try { player?.stop(); player?.release() } catch (_: Exception) {}
        player = null
        try { tts?.stop() } catch (_: Exception) {}
    }

    private fun pcmToWav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val out = ByteArrayOutputStream(44 + pcm.size)
        val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put("RIFF".toByteArray())
        hdr.putInt(36 + pcm.size)
        hdr.put("WAVEfmt ".toByteArray())
        hdr.putInt(16)
        hdr.putShort(1)
        hdr.putShort(1)
        hdr.putInt(sampleRate)
        hdr.putInt(sampleRate * 2)
        hdr.putShort(2)
        hdr.putShort(16)
        hdr.put("data".toByteArray())
        hdr.putInt(pcm.size)
        out.write(hdr.array())
        out.write(pcm)
        return out.toByteArray()
    }

    private fun transcribeGroq(wavBytes: ByteArray): String? {
        val key = BuildConfig.GROQ_KEY
        if (key.isBlank()) return null
        return try {
            val boundary = "----ApexBoundary${System.currentTimeMillis()}"
                        val sttUrl = String(Base64.decode("aHR0cHM6Ly9hcGkuZ3JvcS5jb20vb3BlbmFpL3YxL2F1ZGlvL3RyYW5zY3JpcHRpb25z", Base64.DEFAULT))
            val conn = (URL(sttUrl).openConnection() as HttpURLConnection).apply {

                
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 15000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            DataOutputStream(conn.outputStream).use { dos ->
                fun field(name: String, value: String) {
                    dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
                }
                field("model", "whisper-large-v3-turbo")
                field("language", "ru")
                field("prompt", "Апекс, включи фонарик, открой телеграм, поставь будильник, какая погода, стоп.")
                dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
                dos.write(wavBytes)
                dos.writeBytes("\r\n--$boundary--\r\n")
            }
            if (conn.responseCode in 200..299) {
                val resp = conn.inputStream.bufferedReader().readText()
                JSONObject(resp).optString("text", "").trim().ifBlank { null }
            } else null
        } catch (_: Exception) { null }
    }

    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (isListening || speaking) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        act.runOnUiThread { onVoiceDetected() }
    }

    fun stopSilentMonitor() {}

    @SuppressLint("MissingPermission")
    fun startListen(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            onResult(null); return
        }
        stopSpeak()
        isListening = true
        thread {
            val rate = 16000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            } catch (_: Exception) {
                isListening = false
                act.runOnUiThread { onResult(null) }
                return@thread
            }
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                isListening = false
                act.runOnUiThread { onResult(null) }
                return@thread
            }

            val preRoll = ArrayDeque<ByteArray>()
            val pcmOut = ByteArrayOutputStream()
            val buf = ShortArray(minBuf / 2)
            val byteBuf = ByteBuffer.allocate(buf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            var spoke = false
            var lastVoiceAt = System.currentTimeMillis()
            val startedAt = System.currentTimeMillis()

            try {
                rec.startRecording()
                while (isListening) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sum = 0L
                        byteBuf.clear()
                        for (i in 0 until read) {
                            val s = buf[i]
                            sum += abs(s.toInt())
                            byteBuf.putShort(s)
                        }
                        val chunk = byteBuf.array().copyOf(read * 2)
                        val avg = sum / read
                        val rms = (avg / 140f).coerceIn(0f, 10f)
                        act.runOnUiThread { onRms(rms) }
                        if (!spoke) {
                            preRoll.addLast(chunk)
                            if (preRoll.size > 10) preRoll.removeFirst()
                            if (avg > 65) {
                                spoke = true
                                lastVoiceAt = System.currentTimeMillis()
                                while (preRoll.isNotEmpty()) pcmOut.write(preRoll.removeFirst())
                            }
                        } else {
                            pcmOut.write(chunk)
                            if (avg > 65) lastVoiceAt = System.currentTimeMillis()
                        }
                        val now = System.currentTimeMillis()
                        if (spoke && now - lastVoiceAt > 1150) break
                        if (!spoke && now - startedAt > 5000) break
                        if (now - startedAt > 15000) break
                    }
                }
            } catch (_: Exception) {}
            finally {
                try { rec.stop(); rec.release() } catch (_: Exception) {}
            }

            val raw = pcmOut.toByteArray()
            val text = if (spoke && raw.size > 3200) transcribeGroq(pcmToWav(raw, rate)) else null
            isListening = false
            act.runOnUiThread { onResult(text) }
        }
    }

    fun stopListen() { isListening = false }
    fun destroy() { isListening = false; stopSpeak(); try { tts?.shutdown() } catch (_: Exception) {} }
}
